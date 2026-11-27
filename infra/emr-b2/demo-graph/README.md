# demo-graph: Amazon Neptune Analytics graph for the Ohio demo

One per-run **Amazon Neptune Analytics** graph (service `neptune-graph`, openCypher over HTTPS, every
request signed with SigV4). It holds the coauthorship graph that the EMR Spark run
`ohio-demo-20261127-06` produced (graph run `run-941471ea7036c3e89b70294d35e29fe3`). The label to use in
documents is **Amazon Neptune Analytics (openCypher)**. It is **not** an Amazon Neptune database cluster.

## Why Neptune Analytics and not a Neptune database cluster
The demo VPC `vpc-0ce56f5bff529ff7e` has only private subnets and no internet route, and the organization
policy forbids a NAT gateway. A Neptune database cluster lives inside the VPC and is reachable only from
inside it, so the owner's laptop could not load or query it without a bastion host or VPN, and none exists.
A Neptune Analytics graph needs no VPC resources and can be reached over the internet with IAM
authentication. This root therefore creates the graph with `public_connectivity = true`.

**Security note.** Public connectivity means the endpoint name resolves on the internet. There is no
anonymous access: every request must carry valid IAM credentials (SigV4) of an identity allowed
`neptune-graph:*` actions. This root creates no IAM policy and changes nothing in the VPC. There is no network layer: any principal in the account allowed `neptune-graph:*`, or anyone holding a leaked key of such a principal, can reach the graph from anywhere on the internet. The loaded data is public DBLP-derived data, and the graph exists for hours only.

## Cost (fixed, per hour while the graph exists)
- 16 m-NCU (the smallest size, and the only value this root accepts) costs **0.48 USD per hour** in us-east-2
  (AWS Price List API, usage type `MemoryOptimizedGraphUsage:16-m-NCU`).
- `replica_count = 0` is set on purpose: the provider default is 1, which would double the price.
- Billing runs until the graph is deleted. A demo session of two hours costs about 1 USD. **Destroy the
  graph within hours of creating it** (teardown below). Do not leave it overnight (about 11.5 USD per day).

## Contents
- `main.tf`: the graph `scholarchain-demo-graph-<demo_run_id>`, 16 m-NCU, no replica, deletion protection off.
  The provider deletes without a final snapshot.
- `scripts/ohio-graph-load.py`: dry run by default; `--apply` loads. Reads the already prepared
  `dynamodb-items.ndjson` (from `scripts/ohio-store-prepare.py`), verifies its sha256 against
  `load-report.json`, and loads with idempotent `UNWIND ... MERGE` batches of 25 rows. Afterwards it counts
  nodes and relationships of this graph run and fails if a count differs from the input.
- `scripts/ohio-graph-query.py`: read-only queries (coauthors, shortest path, two-hop neighbourhood, edge
  evidence). Plan only unless `--run` is given. Every result row shows run id, policy version and evidence
  class.
- `scripts/tests/test_ohio_graph.py`: offline tests with a fake client. No AWS call.

## Graph model
Nodes: `Researcher` (id, window, metrics, community, provenance), `Community` (id, size, internal and cross
edge counts), `Evidence` (one per supporting work and mention pair). Relationships: `COAUTHOR` (from
researcherA to researcherB; weight, first and last year, supporting work ids as a JSON string),
`MEMBER_OF` (researcher to community), `HAS_EVIDENCE` (researcher to evidence, both endpoints).
Every node and relationship carries `graphRunId`, `mappingPolicyVersion`, `mappingRunId`, `evidenceClass`,
`sourceContentHash` and `loaderVersion`. Only scalar properties are stored; list values are JSON strings.
Expected counts for run 06: 12 Researcher, 5 Community, 14 COAUTHOR, 14 Evidence, 12 MEMBER_OF,
28 HAS_EVIDENCE. The loader derives the expected counts from the input and compares them.

## Owner-typed commands
Prerequisites: AWS profile `scholarchain-ohio` logged in; the venv from the store README with
`botocore[crt]` (`/home/namkhanh/work/ohio-store/venv/bin/pip install boto3 'botocore[crt]'`). No pyarrow is
needed. The data directory is the one prepared for the store step.

1. Create the graph, from `infra/emr-b2/demo-graph` (the plan must say `1 to add, 0 to change, 0 to destroy`):
   ```
   cd infra/emr-b2/demo-graph
   export AWS_PROFILE=scholarchain-ohio AWS_REGION=us-east-2
   cp variables.tfvars.example demo.auto.tfvars      # then set demo_run_id = "ohio-demo-20261127-06"
   terraform init -input=false -plugin-dir=/home/namkhanh/ScholarChain/infra/emr-b2/demo-single/.terraform/providers
   terraform plan -input=false -out=demo.tfplan
   sha256sum demo.tfplan
   terraform show demo.tfplan | grep '^Plan:'
   terraform apply demo.tfplan
   cp terraform.tfstate ~/demo-graph-06.tfstate.bak
   cd ../../..
   ```
   Creating a graph takes several minutes; apply waits for it (timeout 30 minutes). If the organization
   policy denies `neptune-graph:CreateGraph`, apply fails immediately and nothing is left to pay for.
2. Dry run (no AWS call), from the repository root:
   ```
   /home/namkhanh/work/ohio-store/venv/bin/python scripts/ohio-graph-load.py --data-dir /home/namkhanh/work/ohio-store/store06-final --graph-name scholarchain-demo-graph-ohio-demo-20261127-06 --expect-run ohio-demo-20261127-06 --expect-graph-run run-941471ea7036c3e89b70294d35e29fe3
   ```
3. Load (writes; safe to run again, MERGE is idempotent):
   ```
   export AWS_PROFILE=scholarchain-ohio AWS_REGION=us-east-2
   /home/namkhanh/work/ohio-store/venv/bin/python scripts/ohio-graph-load.py --data-dir /home/namkhanh/work/ohio-store/store06-final --graph-name scholarchain-demo-graph-ohio-demo-20261127-06 --expect-run ohio-demo-20261127-06 --expect-graph-run run-941471ea7036c3e89b70294d35e29fe3 --apply
   ```
   It ends with `COUNTS OK` and exit code 0, or `MISMATCH` and exit code 1.
4. Query (plan only without `--run`):
   ```
   Q="/home/namkhanh/work/ohio-store/venv/bin/python scripts/ohio-graph-query.py --run-id ohio-demo-20261127-06 --graph-run run-941471ea7036c3e89b70294d35e29fe3"
   $Q --sample --run
   $Q --coauthors scr1:a41311110b9a3032c34acfae69f66a27 --run
   $Q --path scr1:a41311110b9a3032c34acfae69f66a27 scr1:b3b7e7f6a5634b2e8696d6d888918d7f --run
   $Q --neighbors scr1:a41311110b9a3032c34acfae69f66a27 --run
   $Q --evidence ce1:017df8eadd0a5d98c034dc9d59c9c104 --run
   ```
5. Teardown with a reviewed plan, not an auto-approved one, from `infra/emr-b2/demo-graph`:
   ```
   cd infra/emr-b2/demo-graph
   export AWS_PROFILE=scholarchain-ohio AWS_REGION=us-east-2
   terraform plan -destroy -input=false -out=teardown.tfplan
   terraform show teardown.tfplan | grep '^Plan:'     # must read: 0 to add, 0 to change, 1 to destroy
   terraform apply teardown.tfplan
   aws neptune-graph list-graphs --query "graphs[?name=='scholarchain-demo-graph-ohio-demo-20261127-06'] | length(@)" --output text    # must print 0
   ```
   Teardown is irreversible: the graph and everything loaded into it are deleted. Keep the local state file
   until `list-graphs` shows the graph is gone.

## Observed on 2026-11-27 (owner-typed apply, run 06)
- Creation under the organization policy: succeeded (3 m 25 s, graph `g-bm4wr5xae9`).
- The load ran with `UNWIND ... MERGE` batches and ended `COUNTS OK` (12 Researcher, 5 Community, 14 COAUTHOR,
  14 Evidence, 12 MEMBER_OF, 28 HAS_EVIDENCE).
- Sample, coauthors, neighbours (two hops), edge evidence and shortest-path queries returned rows with run id,
  policy version and evidence class.
- Neptune Analytics rejected `p = shortestPath(...)` ("NamedPatternPart in MATCH clause is not supported in this
  release"). The path query is therefore the fewest-hops match of an unnamed variable-length pattern.
- The hourly price (0.48 USD) is from the AWS Price List API, not from a bill.

## Not verified
- The real bill, and behaviour of the same statements at a larger scale (the sample has 12 researchers).
