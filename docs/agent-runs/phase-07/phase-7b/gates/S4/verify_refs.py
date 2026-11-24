import re
import sys

R = '/home/namkhanh/ScholarChain-phase07-storage/'
S = R + 'modules/storage/src/main/scala/scholarchain/storage/'
T = R + 'modules/storage/src/test/scala/scholarchain/storage/'
A = R + 'tests/adversarial/storage/src/test/scala/scholarchain/adversarial/storage/'
C = R + 'modules/core/src/main/scala/scholarchain/domain/'


def lines(f):
    return open(f).read().split('\n')


def find(f, pat):
    r = re.compile(pat)
    return [i + 1 for i, l in enumerate(lines(f)) if r.search(l)]


def test_line(f, name):
    L = lines(f)
    for i, l in enumerate(L):
        if name in l:
            if 'test(' in l:
                return i + 1
            if i > 0 and L[i - 1].strip() == 'test(':
                return i
    return None


# (label, file, line cited in UPSTREAM-VALIDATION.md, 're' anchor regex | 't' test name substring)
refs = [
    ('NeptuneLoadInput', S + 'neptune/LoadFiles.scala', 342, 're', r'^final case class NeptuneLoadInput\('),
    ('GraphLoadInput', S + 'common/GraphCounts.scala', 170, 're', r'^final case class GraphLoadInput\('),
    ('CanonicalResearcher', C + 'SourceRecords.scala', 429, 're', r'case class CanonicalResearcher\('),
    ('researcher-v1', C + 'SourceRecords.scala', 445, 're', r'"researcher-v1"'),
    ('WorkRecord', C + 'SourceRecords.scala', 245, 're', r'case class WorkRecord\('),
    ('work-v1', C + 'SourceRecords.scala', 266, 're', r'"work-v1"'),
    ('AuthorshipRecord', C + 'SourceRecords.scala', 598, 're', r'case class AuthorshipRecord\('),
    ('AuthorMention', C + 'SourceRecords.scala', 132, 're', r'case class AuthorMention\('),
    ('authorship-v1', C + 'SourceRecords.scala', 613, 're', r'"authorship-v1"'),
    ('author-mention-v1', C + 'SourceRecords.scala', 148, 're', r'"author-mention-v1"'),
    ('CoauthorEdge', C + 'GraphRecords.scala', 18, 're', r'case class CoauthorEdge\('),
    ('coauthor-edge-v1', C + 'GraphRecords.scala', 38, 're', r'"coauthor-edge-v1"'),
    ('Provenance', C + 'SourceRecords.scala', 22, 're', r'case class Provenance\('),
    ('provenance-v1', C + 'SourceRecords.scala', 37, 're', r'"provenance-v1"'),
    ('SupportingWorks', S + 'common/GraphCounts.scala', 9, 're', r'^final case class SupportingWorks\('),
    ('supporting-works-v1', S + 'common/GraphCounts.scala', 13, 're', r'"storage-supporting-works-v1"'),
    ('SuppliedGraphCounts', S + 'common/GraphCounts.scala', 65, 're', r'^final case class SuppliedGraphCounts\('),
    ('supplied-graph-counts-v1', S + 'common/GraphCounts.scala', 77, 're', r'"storage-supplied-graph-counts-v1"'),
    ('TextChunkInput', S + 'neptune/LoadFiles.scala', 323, 're', r'^final case class TextChunkInput\('),
    ('GraphCountCheck.problems', S + 'common/GraphCounts.scala', 184, 're', r'^  def problems\(counts: SuppliedGraphCounts'),
    ('LoadFileBuilder.build', S + 'neptune/LoadFiles.scala', 649, 're', r'^  def build\(input: NeptuneLoadInput\)'),
    ('LoadValidation.validate', S + 'neptune/LoadValidation.scala', 73, 're', r'^  def validate\('),
    ('validateParsed', S + 'neptune/LoadValidation.scala', 93, 're', r'^  def validateParsed\('),
    ('RequiredNodeProperties (36)', S + 'neptune/LoadValidation.scala', 36, 're', r'val RequiredNodeProperties'),
    ('RequiredRelationshipProperties end (71)', S + 'neptune/LoadValidation.scala', 71, 're', r'Vector\("edgeId", "policyVersion", "runId", "sourceEvidence"\)'),
    ('NeptuneGraphLoader.prepare', S + 'neptune/BulkLoad.scala', 383, 're', r'^  def prepare\('),
    ('NeptuneGraphLoader.load', S + 'neptune/BulkLoad.scala', 453, 're', r'^  def load\(input: NeptuneLoadInput\)'),
    ('NeptuneLoadManifest', S + 'neptune/LoadManifest.scala', 72, 're', r'^final case class NeptuneLoadManifest\('),
    ('load-manifest-v1', S + 'neptune/LoadManifest.scala', 114, 're', r'"storage-neptune-load-manifest-v1"'),
    ('VectorDocument', S + 'vectors/VectorLoader.scala', 13, 're', r'^final case class VectorDocument\('),
    ('VectorIndexKind', S + 'vectors/VectorIndex.scala', 49, 're', r'^enum VectorIndexKind'),
    ('VectorIndexSpec', S + 'vectors/VectorIndex.scala', 129, 're', r'^final case class VectorIndexSpec\('),
    ('IndexDefinition', S + 'vectors/VectorIndex.scala', 60, 're', r'^final case class IndexDefinition\('),
    ('EmbeddingPin', S + 'vectors/VectorIndex.scala', 116, 're', r'^final case class EmbeddingPin\('),
    ('binding-v1', S + 'vectors/VectorLoader.scala', 119, 're', r'"storage-vector-index-binding-v1"'),
    ('MetadataSchema', S + 'vectors/VectorMetadata.scala', 55, 're', r'^object MetadataSchema'),
    ('MetadataSchema.problems', S + 'vectors/VectorMetadata.scala', 153, 're', r'^  def problems\(spec: VectorIndexSpec'),
    ('metadata-v1', S + 'vectors/VectorMetadata.scala', 57, 're', r'"storage-vector-metadata-v1"'),
    ('VectorChecks', S + 'vectors/VectorStore.scala', 64, 're', r'^object VectorChecks'),
    ('VectorLoader.record', S + 'vectors/VectorLoader.scala', 164, 're', r'^  def record\(spec: VectorIndexSpec'),
    ('VectorLoader.load', S + 'vectors/VectorLoader.scala', 314, 're', r'^  def load\(spec: VectorIndexSpec'),
    ('VectorFilters', S + 'vectors/VectorFilter.scala', 32, 're', r'^object VectorFilters'),
    ('SFS:17', T + 'fixture/SyntheticFixtureSpec.scala', 17, 't', 'every fixture file equals the builder output'),
    ('SFS:22', T + 'fixture/SyntheticFixtureSpec.scala', 22, 't', 'the stored fixture decodes through the core codecs'),
    ('SFS:110', T + 'fixture/SyntheticFixtureSpec.scala', 110, 't', 'the semantic document is content-addressed'),
    ('SFS:125', T + 'fixture/SyntheticFixtureSpec.scala', 125, 't', 'synthetic vectors are deterministic'),
    ('LFS:36', T + 'neptune/LoadFilesSpec.scala', 36, 't', 'every load file and the load manifest equal'),
    ('LFS:180', T + 'neptune/LoadFilesSpec.scala', 180, 't', 'the serialized fixture validates'),
    ('LFS:184', T + 'neptune/LoadFilesSpec.scala', 184, 't', 'records the input cannot represent are refused'),
    ('GCC:32', T + 'common/GraphCountCheckSpec.scala', 32, 't', 'the supplied fixture counts agree'),
    ('GCC:37', T + 'common/GraphCountCheckSpec.scala', 37, 't', 'every supplied count that disagrees'),
    ('GCC:45', T + 'common/GraphCountCheckSpec.scala', 45, 't', 'a supplied weight different from jointPublicationCount'),
    ('GCC:52', T + 'common/GraphCountCheckSpec.scala', 52, 't', 'an incomplete or unknown supporting-work set'),
    ('GCC:65', T + 'common/GraphCountCheckSpec.scala', 65, 't', 'does not list both endpoints as accepted authors'),
    ('GCC:72', T + 'common/GraphCountCheckSpec.scala', 72, 't', 'supplied counts round-trip through their codec'),
    ('NLS:35', T + 'neptune/NeptuneLoaderSpec.scala', 35, 't', 'a clean load stages ten files'),
    ('NLS:150', T + 'neptune/NeptuneLoaderSpec.scala', 150, 't', 'an invalid load stages nothing'),
    ('LPS:38 assertRefused', T + 'neptune/LoadProvenanceSpec.scala', 38, 're', r'private def assertRefused'),
    ('LPS:98', T + 'neptune/LoadProvenanceSpec.scala', 98, 't', 'a coauthor edge produced under another policy'),
    ('LPS:105', T + 'neptune/LoadProvenanceSpec.scala', 105, 't', 'an edge whose provenance policy differs'),
    ('LPS:114', T + 'neptune/LoadProvenanceSpec.scala', 114, 't', 'an authorship produced under another policy'),
    ('LPS:129', T + 'neptune/LoadProvenanceSpec.scala', 129, 't', 'a researcher produced under another policy'),
    ('LPS:150', T + 'neptune/LoadProvenanceSpec.scala', 150, 't', 'serialized policyVersion or runId that differ'),
    ('LPS:256', T + 'neptune/LoadProvenanceSpec.scala', 256, 't', 'a supplied unresolved count that leaves out CONFLICT'),
    ('LPS:266', T + 'neptune/LoadProvenanceSpec.scala', 266, 't', 'a mention resolution that is not a core match outcome'),
    ('LPS:290', T + 'neptune/LoadProvenanceSpec.scala', 290, 't', 'a supportingWorksPointer that is not an artifact pointer'),
    ('LVS:49', T + 'neptune/LoadValidationSpec.scala', 49, 't', 'a missing endpoint is rejected'),
    ('LVS:61', T + 'neptune/LoadValidationSpec.scala', 61, 't', 'a self-pair is rejected'),
    ('LVS:68', T + 'neptune/LoadValidationSpec.scala', 68, 't', 'swapped COAUTHORED_WITH endpoint order'),
    ('LVS:78', T + 'neptune/LoadValidationSpec.scala', 78, 't', 'a duplicate relationship ID is rejected'),
    ('LVS:88', T + 'neptune/LoadValidationSpec.scala', 88, 't', 'collaboration years outside the window'),
    ('LVS:95', T + 'neptune/LoadValidationSpec.scala', 95, 't', 'first collaboration year after the last'),
    ('LVS:105', T + 'neptune/LoadValidationSpec.scala', 105, 't', 'a window other than the load window'),
    ('LVS:111', T + 'neptune/LoadValidationSpec.scala', 111, 't', 'a weight that differs from the supporting-work count'),
    ('LVS:118', T + 'neptune/LoadValidationSpec.scala', 118, 't', 'weights are never accumulated'),
    ('LVS:123', T + 'neptune/LoadValidationSpec.scala', 123, 't', 'an unknown supporting work is rejected'),
    ('LVS:132', T + 'neptune/LoadValidationSpec.scala', 132, 't', 'a supporting work that one endpoint did not author'),
    ('LVS:144', T + 'neptune/LoadValidationSpec.scala', 144, 't', 'a missing supporting-work set or pointer'),
    ('LVS:155', T + 'neptune/LoadValidationSpec.scala', 155, 't', 'supplied counts that differ from the files'),
    ('LVS:163', T + 'neptune/LoadValidationSpec.scala', 163, 't', 'a RESOLVES_TO from an unresolved mention'),
    ('LVS:188', T + 'neptune/LoadValidationSpec.scala', 188, 't', 'a relationship ID that is not the core formula'),
    ('LVS:203', T + 'neptune/LoadValidationSpec.scala', 203, 't', 'wrong endpoint labels and node ID grammar'),
    ('LVS:226', T + 'neptune/LoadValidationSpec.scala', 226, 't', 'byte-level defects in the serialized files'),
    ('LVS:248', T + 'neptune/LoadValidationSpec.scala', 248, 't', 'a file of a pending class is refused'),
    ('LVS:260', T + 'neptune/LoadValidationSpec.scala', 260, 't', 'N2 current behavior'),
    ('NAS:191', A + 'NeptuneAdversarialSpec.scala', 191, 't', 'the hand-built baseline graph is valid'),
    ('NAS:197', A + 'NeptuneAdversarialSpec.scala', 197, 't', 'a self-pair is refused'),
    ('NAS:210', A + 'NeptuneAdversarialSpec.scala', 210, 't', 'swapped (non-canonical) endpoint order'),
    ('NAS:217', A + 'NeptuneAdversarialSpec.scala', 217, 't', 'a COAUTHORED_WITH ID that is not the core coauthorEdgeId'),
    ('NAS:230', A + 'NeptuneAdversarialSpec.scala', 230, 't', 'a duplicate relationship ID is refused'),
    ('NAS:240', A + 'NeptuneAdversarialSpec.scala', 240, 't', 'a window other than the load window is refused'),
    ('NAS:254', A + 'NeptuneAdversarialSpec.scala', 254, 't', 'collaboration years outside the window are refused'),
    ('NAS:276', A + 'NeptuneAdversarialSpec.scala', 276, 't', 'first collaboration year after the last is refused'),
    ('NAS:283', A + 'NeptuneAdversarialSpec.scala', 283, 't', 'first and last years that differ from the supporting works'),
    ('NAS:290', A + 'NeptuneAdversarialSpec.scala', 290, 't', 'a weight that differs from the supporting-work count is refused'),
    ('NAS:302', A + 'NeptuneAdversarialSpec.scala', 302, 't', 'an unknown supporting work, or one not AUTHORED'),
    ('NAS:329', A + 'NeptuneAdversarialSpec.scala', 329, 't', 'a coauthor edge with no supplied supporting-work set'),
    ('NAS:346', A + 'NeptuneAdversarialSpec.scala', 346, 't', 'a relationship with a missing endpoint node'),
    ('NAS:364', A + 'NeptuneAdversarialSpec.scala', 364, 't', 'supplied counts that differ from the rows'),
    ('NAS:376', A + 'NeptuneAdversarialSpec.scala', 376, 't', 'duplicate node IDs and nodeId properties'),
    ('NAS:389', A + 'NeptuneAdversarialSpec.scala', 389, 't', "node IDs outside their label's core grammar"),
    ('NAS:431', A + 'NeptuneAdversarialSpec.scala', 431, 't', 'malformed CSV quoting and record endings'),
    ('NAS:454', A + 'NeptuneAdversarialSpec.scala', 454, 't', 'invalid UTF-8 is refused'),
    ('NAS:460', A + 'NeptuneAdversarialSpec.scala', 460, 't', 'malformed headers are refused'),
    ('NAS:488', A + 'NeptuneAdversarialSpec.scala', 488, 't', 'a row label that differs from its file'),
    ('NAS:501', A + 'NeptuneAdversarialSpec.scala', 501, 't', 'relationship headers out of system order'),
    ('NAS:509', A + 'NeptuneAdversarialSpec.scala', 509, 't', 'file names outside the contract'),
    ('VVS:80', T + 'vectors/VectorValidationSpec.scala', 80, 't', 'the five sample documents build valid records'),
    ('VVS:122', T + 'vectors/VectorValidationSpec.scala', 122, 't', 'wrong dimension, NaN, Infinity'),
    ('VVS:146', T + 'vectors/VectorValidationSpec.scala', 146, 't', 'key length is bounded'),
    ('VVS:153', T + 'vectors/VectorValidationSpec.scala', 153, 't', 'missing, unexpected, ill-typed and loader-owned metadata'),
    ('VVS:187', T + 'vectors/VectorValidationSpec.scala', 187, 't', 'oversized metadata is rejected'),
    ('VVS:204', T + 'vectors/VectorValidationSpec.scala', 204, 't', 'a document of another embedding pin'),
    ('VLS:33', T + 'vectors/VectorLoaderSpec.scala', 33, 't', 'golden examples: the index binding'),
    ('VLS:54', T + 'vectors/VectorLoaderSpec.scala', 54, 't', 'a clean load writes text first'),
    ('VLS:91', T + 'vectors/VectorLoaderSpec.scala', 91, 't', 'a later run with identical text and embedding'),
    ('VLS:105', T + 'vectors/VectorLoaderSpec.scala', 105, 't', 'conflicting content under an existing key'),
    ('VLS:116', T + 'vectors/VectorLoaderSpec.scala', 116, 't', 'a different embedding model or configuration is rejected'),
    ('VLS:159', T + 'vectors/VectorLoaderSpec.scala', 159, 't', 'duplicate keys in one load are rejected'),
    ('VLS:180', T + 'vectors/VectorLoaderSpec.scala', 180, 't', 'invalid documents are rejected and valid ones'),
    ('VFS:37', T + 'vectors/VectorFilterSpec.scala', 37, 't', '$startsWith is rejected unless'),
    ('VFS:47', T + 'vectors/VectorFilterSpec.scala', 47, 't', 'malformed and unsupported filters are rejected'),
    ('VSAS:108', A + 'VectorStoreAdversarialSpec.scala', 108, 't', 'every document of a key that appears twice'),
    ('VSAS:140', A + 'VectorStoreAdversarialSpec.scala', 140, 't', 'the same key with different content in a later load'),
    ('VSAS:170', A + 'VectorStoreAdversarialSpec.scala', 170, 't', 'another embedding model or configuration revision'),
    ('VSAS:197', A + 'VectorStoreAdversarialSpec.scala', 197, 't', 'a stored vector of another model under the same key'),
    ('VSAS:217', A + 'VectorStoreAdversarialSpec.scala', 217, 't', 'a vector whose dimension differs'),
    ('VSAS:237', A + 'VectorStoreAdversarialSpec.scala', 237, 't', 'NaN, +Infinity, -Infinity and float32 overflow'),
    ('VSAS:260', A + 'VectorStoreAdversarialSpec.scala', 260, 't', 'an all-zero vector is refused under cosine'),
    ('VSAS:280', A + 'VectorStoreAdversarialSpec.scala', 280, 't', 'documents missing required metadata'),
    ('VSAS:338', A + 'VectorStoreAdversarialSpec.scala', 338, 't', 'oversized filterable metadata is Rejected'),
    ('VSAS:371', A + 'VectorStoreAdversarialSpec.scala', 371, 't', "under storage's ASSUMED byte accounting"),
    ('VSAS:405', A + 'VectorStoreAdversarialSpec.scala', 405, 't', 'metadata keys outside the contract'),
    ('VSAS:454', A + 'VectorStoreAdversarialSpec.scala', 454, 't', 'vector keys are 1 to 1024 characters'),
    ('VSAS:483', A + 'VectorStoreAdversarialSpec.scala', 483, 't', '$startsWith is accepted only on an index declared ENHANCED'),
    ('VSAS:504', A + 'VectorStoreAdversarialSpec.scala', 504, 't', 'empty $and, $or, $in and $nin are refused'),
    ('VSAS:513', A + 'VectorStoreAdversarialSpec.scala', 513, 't', 'wrong operand types are refused'),
    ('VSAS:541', A + 'VectorStoreAdversarialSpec.scala', 541, 't', 'malformed, unsupported and non-filterable filters'),
]

bad = 0
for label, f, cited, kind, pat in refs:
    if kind == 're':
        h = find(f, pat)
        actual = h[0] if len(h) == 1 else h
    else:
        actual = test_line(f, pat)
    ok = actual == cited
    bad += 0 if ok else 1
    print(('OK  ' if ok else 'DIFF'), label, 'cited', cited, 'actual', actual)
print('refs', len(refs), 'diffs', bad)
sys.exit(1 if bad else 0)
