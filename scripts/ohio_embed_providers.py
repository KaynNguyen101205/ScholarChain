"""Embedding providers for the Ohio demo store: one small interface, four implementations.

    provider.embed(texts, input_type) -> list of L2-normalised float vectors (input_type is
    "document" or "query"); provider.cost_record() -> a JSON-able usage record.

  voyage         Voyage AI HTTPS API (POST https://api.voyageai.com/v1/embeddings), standard library
                 only. Default model voyage-4-lite. Key ONLY from the environment variable
                 VOYAGE_API_KEY; it is never logged, printed, stored or put into an exception.
  local          fastembed (ONNX) on the machine that runs the script, default BAAI/bge-small-en-v1.5
                 (384 dimensions). No AWS and no API key; the text never leaves the machine.
  bedrock        Amazon Bedrock bedrock-runtime invoke_model (Titan Text Embeddings V2 or Cohere
                 Embed v4). Kept configurable. In this account the Ohio quotas are 0, so calls fail
                 with ThrottlingException; the adapter reports that cleanly.
  deterministic  The deterministic-fixture-v1 hash vectors (NOT semantic) of ohio_store_common.

Every provider validates the vector count, the dimension and that all values are finite, and L2
normalises the output (cosine distance in S3 Vectors then equals one minus the dot product).
No network or AWS call happens at import time or when a provider is only described.
"""
import json
import math
import os
import re
import time
import urllib.error
import urllib.request

VOYAGE_URL = "https://api.voyageai.com/v1/embeddings"
VOYAGE_DEFAULT_MODEL = "voyage-4-lite"
VOYAGE_DIMENSIONS = (256, 512, 1024, 2048)        # official docs: output_dimension values
VOYAGE_BATCH = 12                                   # texts per request; the service allows 1,000, but a key without a payment method is limited to 3 requests and 10,000 tokens a minute (run 29: 53 texts in one request, about 16,000 tokens, got HTTP 429 five times)
VOYAGE_GAP_S = 25                                   # pause between requests so that 12 texts of about 300 tokens stay under 10,000 tokens a minute
VOYAGE_PRICE_PER_MILLION_USD = 0.02                 # voyage-4-lite list price; first 200M tokens free
TITAN_MODEL = "amazon.titan-embed-text-v2:0"
TITAN_DIMENSIONS = (256, 512, 1024)
COHERE_MODEL = "global.cohere.embed-v4:0"           # inference profile; the base id needs a profile
COHERE_DIMENSIONS = (256, 512, 1024, 1536)
COHERE_BATCH = 96                                   # docs: at most 96 texts per call
LOCAL_MODELS = {                                    # model -> (dimension, tag)
    "BAAI/bge-small-en-v1.5": (384, "bgesmall"),
    "BAAI/bge-base-en-v1.5": (768, "bgebase"),
    "sentence-transformers/all-MiniLM-L6-v2": (384, "minilm"),
}
LOCAL_DEFAULT_MODEL = "BAAI/bge-small-en-v1.5"
DETERMINISTIC_LABEL = "deterministic-fixture-v1"
KNOWN_TAGS = {VOYAGE_DEFAULT_MODEL: "voyage4lite", "voyage-4": "voyage4", "voyage-4-large": "voyage4large",
              TITAN_MODEL: "titanv2", COHERE_MODEL: "cohere4", "us.cohere.embed-v4:0": "cohere4us",
              "cohere.embed-v4:0": "cohere4base"}
TAG_RE = re.compile(r"[a-z0-9]{2,20}")
MAX_TEXT_CHARS = 50000
MAX_ATTEMPTS = 5


class EmbedError(Exception):
    """A provider failed. The message never contains a credential."""


def l2_normalize(vec):
    norm = math.sqrt(sum(x * x for x in vec))
    if not math.isfinite(norm) or norm == 0.0:
        raise EmbedError("a vector has zero or non-finite length and cannot be normalised")
    return [x / norm for x in vec]


def check_vectors(vectors, count, dimension):
    """Exit-style validation: right count, right dimension, finite floats. Returns the vectors."""
    if not isinstance(vectors, list) or len(vectors) != count:
        raise EmbedError("expected %d vectors, got %s" % (
            count, len(vectors) if isinstance(vectors, list) else type(vectors).__name__))
    for i, v in enumerate(vectors):
        if not isinstance(v, (list, tuple)) or len(v) != dimension:
            raise EmbedError("vector %d has dimension %s, expected %d" % (
                i, len(v) if isinstance(v, (list, tuple)) else "?", dimension))
        for x in v:
            if isinstance(x, bool) or not isinstance(x, (int, float)) or not math.isfinite(x):
                raise EmbedError("vector %d has a non-finite or non-numeric value" % i)
    return vectors


def tag_for(model):
    tag = KNOWN_TAGS.get(model) or re.sub(r"[^a-z0-9]", "", model.lower())[:20]
    if not TAG_RE.fullmatch(tag):
        raise EmbedError("cannot derive an index tag from model %r" % (model,))
    return tag


def estimate_tokens(texts):
    return sum((len(t) + 3) // 4 for t in texts)


class Provider:
    name = "base"

    def __init__(self, model, dimension, tag, price_per_million_usd):
        self.model, self.dimension, self.tag = model, dimension, tag
        self.price_per_million_usd = price_per_million_usd
        self.calls = 0
        self.tokens = 0
        self.tokens_estimated = False

    def _embed(self, texts, input_type):
        raise NotImplementedError

    def embed(self, texts, input_type="document"):
        if input_type not in ("document", "query"):
            raise EmbedError("input_type must be document or query")
        if not isinstance(texts, list) or not texts:
            raise EmbedError("texts must be a non-empty list")
        for t in texts:
            if not isinstance(t, str) or not t.strip() or len(t) > MAX_TEXT_CHARS:
                raise EmbedError("every text must be a non-empty string of at most %d characters"
                                 % MAX_TEXT_CHARS)
        vectors = check_vectors(self._embed(texts, input_type), len(texts), self.dimension)
        return [l2_normalize([float(x) for x in v]) for v in vectors]

    def cost_record(self):
        usd = None
        if self.price_per_million_usd is not None:
            usd = round(self.tokens * self.price_per_million_usd / 1e6, 8)
        return {"provider": self.name, "model": self.model, "dimension": self.dimension,
                "calls": self.calls, "tokens": self.tokens,
                "tokensEstimated": self.tokens_estimated,
                "listPriceUsdPerMillionTokens": self.price_per_million_usd,
                "estimatedUsdAtListPrice": usd}

    def __repr__(self):
        return "<%s model=%s dimension=%d>" % (type(self).__name__, self.model, self.dimension)


class DeterministicProvider(Provider):
    name = "deterministic"

    def __init__(self, model=DETERMINISTIC_LABEL, dimension=512):
        super().__init__(model, dimension, "deterministic", 0.0)

    def _embed(self, texts, input_type):
        import ohio_store_common as C  # imported late: the module is next to this file
        self.calls += 1
        self.tokens_estimated = True
        self.tokens += estimate_tokens(texts)
        return [C.embed(t, self.dimension) for t in texts]


class LocalProvider(Provider):
    name = "local"

    def __init__(self, model=LOCAL_DEFAULT_MODEL, dimension=None, engine=None):
        if model not in LOCAL_MODELS:
            raise EmbedError("unknown local model %r; known: %s" % (model, ", ".join(sorted(LOCAL_MODELS))))
        dim, tag = LOCAL_MODELS[model]
        if dimension not in (None, dim):
            raise EmbedError("model %s has the fixed dimension %d" % (model, dim))
        super().__init__(model, dim, tag, 0.0)
        self._engine = engine

    def _load(self):
        if self._engine is None:
            from fastembed import TextEmbedding  # downloads the ONNX model on first use
            self._engine = TextEmbedding(model_name=self.model)
        return self._engine

    def _embed(self, texts, input_type):
        engine = self._load()
        self.calls += 1
        self.tokens_estimated = True
        self.tokens += estimate_tokens(texts)
        gen = engine.query_embed(texts) if input_type == "query" else engine.embed(texts)
        return [[float(x) for x in v] for v in gen]


def default_post(url, headers, body, timeout):
    """(status, body bytes). HTTP error statuses are returned; network errors raise URLError."""
    req = urllib.request.Request(url, data=body, headers=headers, method="POST")
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            return resp.status, resp.read()
    except urllib.error.HTTPError as e:
        try:
            return e.code, e.read()
        finally:
            e.close()


class VoyageProvider(Provider):
    name = "voyage"

    def __init__(self, model=VOYAGE_DEFAULT_MODEL, dimension=512, env=None, post=None,
                 sleep=time.sleep, timeout=60):
        if dimension not in VOYAGE_DIMENSIONS:
            raise EmbedError("voyage output_dimension must be one of %s" % (VOYAGE_DIMENSIONS,))
        super().__init__(model, dimension, tag_for(model), VOYAGE_PRICE_PER_MILLION_USD)
        key = (os.environ if env is None else env).get("VOYAGE_API_KEY", "")
        if not isinstance(key, str) or len(key) < 8 or any(c.isspace() for c in key):
            raise EmbedError("set VOYAGE_API_KEY in the environment (never printed or stored)")
        self._key = key
        self._post, self._sleep, self._timeout = post or default_post, sleep, timeout

    def _clean(self, text):
        return str(text).replace(self._key, "[redacted]")[:200]

    def _request(self, batch, input_type):
        body = json.dumps({"input": batch, "model": self.model, "input_type": input_type,
                           "output_dimension": self.dimension, "output_dtype": "float",
                           "truncation": True}).encode("utf-8")
        headers = {"Content-Type": "application/json", "Authorization": "Bearer " + self._key}
        last = "no attempt"
        for attempt in range(MAX_ATTEMPTS):
            try:
                status, raw = self._post(VOYAGE_URL, headers, body, self._timeout)
            except (urllib.error.URLError, OSError, TimeoutError) as e:
                status, raw = None, b""
                last = "network error " + type(e).__name__
            else:
                if status == 200:
                    return raw
                last = "HTTP %s" % status
                if status not in (429, 500, 502, 503, 504):
                    detail = ""
                    try:
                        detail = self._clean(json.loads(raw.decode("utf-8")).get("detail", ""))
                    except (ValueError, AttributeError, UnicodeDecodeError):
                        pass
                    raise EmbedError("voyage request refused: HTTP %s %s" % (status, detail))
            if attempt + 1 < MAX_ATTEMPTS:
                self._sleep(min(30, 2 ** attempt))
        raise EmbedError("voyage request failed after %d attempts (%s)" % (MAX_ATTEMPTS, last))

    def _embed(self, texts, input_type):
        out = []
        for n in range(0, len(texts), VOYAGE_BATCH):
            batch = texts[n:n + VOYAGE_BATCH]
            if n:
                self._sleep(VOYAGE_GAP_S)
            raw = self._request(batch, input_type)
            self.calls += 1
            try:
                doc = json.loads(raw.decode("utf-8"))
                data = sorted(doc["data"], key=lambda d: d["index"])
                vecs = [d["embedding"] for d in data]
            except (ValueError, KeyError, TypeError, UnicodeDecodeError):
                raise EmbedError("voyage returned an unexpected response shape")
            if len(vecs) != len(batch):
                raise EmbedError("voyage returned %d embeddings for %d texts" % (len(vecs), len(batch)))
            usage = doc.get("usage") if isinstance(doc, dict) else None
            used = usage.get("total_tokens") if isinstance(usage, dict) else None
            if isinstance(used, int) and used >= 0:
                self.tokens += used
            else:
                self.tokens += estimate_tokens(batch)
                self.tokens_estimated = True
            out.extend(vecs)
        return out


class BedrockProvider(Provider):
    name = "bedrock"
    HINTS = {"ThrottlingException": "the account quota for this model in this Region is exhausted or 0",
             "AccessDeniedException": "the model is not allowed for this identity or Region",
             "ValidationException": "the request or the model id was refused",
             "ResourceNotFoundException": "the model id or inference profile does not exist here"}

    def __init__(self, model=TITAN_MODEL, dimension=512, client=None):
        cohere = "cohere" in model
        allowed = COHERE_DIMENSIONS if cohere else TITAN_DIMENSIONS
        if dimension not in allowed:
            raise EmbedError("bedrock dimension for %s must be one of %s" % (model, allowed))
        super().__init__(model, dimension, tag_for(model), None)
        self._cohere, self._client = cohere, client

    def _invoke(self, body):
        if self._client is None:
            raise EmbedError("bedrock needs a bedrock-runtime client")
        try:
            resp = self._client.invoke_model(modelId=self.model, body=json.dumps(body).encode("utf-8"),
                                             contentType="application/json", accept="application/json")
            return json.loads(resp["body"].read())
        except EmbedError:
            raise
        except Exception as e:
            code = getattr(e, "response", {}).get("Error", {}).get("Code") or type(e).__name__
            raise EmbedError("bedrock %s: %s" % (code, self.HINTS.get(code, "the call failed")))

    def _embed(self, texts, input_type):
        out = []
        if self._cohere:
            kind = "search_query" if input_type == "query" else "search_document"
            for n in range(0, len(texts), COHERE_BATCH):
                batch = texts[n:n + COHERE_BATCH]
                doc = self._invoke({"input_type": kind, "texts": batch, "embedding_types": ["float"],
                                    "output_dimension": self.dimension})
                emb = doc.get("embeddings")
                if isinstance(emb, dict):
                    emb = emb.get("float")
                self.calls += 1
                self.tokens += estimate_tokens(batch)
                self.tokens_estimated = True
                if not isinstance(emb, list):
                    raise EmbedError("bedrock returned an unexpected cohere response shape")
                out.extend(emb)
        else:
            for t in texts:
                doc = self._invoke({"inputText": t, "dimensions": self.dimension, "normalize": True})
                self.calls += 1
                used = doc.get("inputTextTokenCount")
                if isinstance(used, int) and used >= 0:
                    self.tokens += used
                else:
                    self.tokens += estimate_tokens([t])
                    self.tokens_estimated = True
                out.append(doc.get("embedding"))
        return out


PROVIDER_NAMES = ("voyage", "local", "bedrock", "deterministic")


def describe_provider(name, model=None, dimension=None):
    """(model, dimension, tag) without any network, key, SDK or model download."""
    if name == "voyage":
        m, d = model or VOYAGE_DEFAULT_MODEL, dimension or 512
        if d not in VOYAGE_DIMENSIONS:
            raise EmbedError("voyage output_dimension must be one of %s" % (VOYAGE_DIMENSIONS,))
        return m, d, tag_for(m)
    if name == "local":
        m = model or LOCAL_DEFAULT_MODEL
        if m not in LOCAL_MODELS:
            raise EmbedError("unknown local model %r" % (m,))
        if dimension not in (None, LOCAL_MODELS[m][0]):
            raise EmbedError("model %s has the fixed dimension %d" % (m, LOCAL_MODELS[m][0]))
        return m, LOCAL_MODELS[m][0], LOCAL_MODELS[m][1]
    if name == "bedrock":
        m, d = model or TITAN_MODEL, dimension or 512
        allowed = COHERE_DIMENSIONS if "cohere" in m else TITAN_DIMENSIONS
        if d not in allowed:
            raise EmbedError("bedrock dimension for %s must be one of %s" % (m, allowed))
        return m, d, tag_for(m)
    if name == "deterministic":
        return DETERMINISTIC_LABEL, dimension or 512, "deterministic"
    raise EmbedError("unknown provider %r (choose %s)" % (name, ", ".join(PROVIDER_NAMES)))


def build_provider(name, model=None, dimension=None, **kw):
    """The provider object. kw: env/post/sleep (voyage), engine (local), client (bedrock)."""
    m, d, _ = describe_provider(name, model, dimension)
    if name == "voyage":
        return VoyageProvider(m, d, **{k: v for k, v in kw.items() if k in ("env", "post", "sleep", "timeout")})
    if name == "local":
        return LocalProvider(m, d, engine=kw.get("engine"))
    if name == "bedrock":
        return BedrockProvider(m, d, client=kw.get("client"))
    return DeterministicProvider(m, d)
