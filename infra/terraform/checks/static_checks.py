"""Evaluate pure Terraform locals and exercise the generated policy subset offline.

Only variables.tf and locals.tf are copied to a temporary directory. The policy
checks model the conditions used here and do not simulate the full AWS IAM engine.
No provider, project state, init, plan, credentials or AWS calls are used.
"""

import copy, fnmatch, json, os, pathlib, shutil, subprocess, tempfile
terraform_root = pathlib.Path(__file__).resolve().parents[1]
environment = {k: v for k, v in os.environ.items() if not k.startswith(('AWS_', 'TF_'))}
environment['CHECKPOINT_DISABLE'] = '1'
checks = []

def check(name, result):
    checks.append((name, bool(result)))

def as_list(value):
    return value if isinstance(value, list) else [value]

def statement_matches(statement, action, resource, context):
    if not any((fnmatch.fnmatchcase(action, a) for a in as_list(statement.get('Action', [])))):
        return False
    if 'Resource' in statement and (not any((fnmatch.fnmatchcase(resource, r) for r in as_list(statement['Resource'])))):
        return False
    if 'NotResource' in statement and any((fnmatch.fnmatchcase(resource, r) for r in as_list(statement['NotResource']))):
        return False
    for operator, conditions in statement.get('Condition', {}).items():
        for key, expected in conditions.items():
            found = context.get(key)
            equal = found in as_list(expected)
            if operator == 'StringEquals' and (not equal):
                return False
            if operator == 'StringNotEquals' and equal:
                return False
            if operator not in ('StringEquals', 'StringNotEquals'):
                raise AssertionError(operator)
    return True

def is_allowed(docs, action, resource, context):
    selected = [s for doc in docs for s in doc['Statement'] if statement_matches(s, action, resource, context)]
    return not any((s['Effect'] == 'Deny' for s in selected)) and any((s['Effect'] == 'Allow' for s in selected))
with tempfile.TemporaryDirectory(prefix='p12-static-check-') as directory:
    environment['TF_CLI_CONFIG_FILE'] = str(pathlib.Path(directory) / 'empty.tfrc')
    pathlib.Path(environment['TF_CLI_CONFIG_FILE']).write_text('', encoding='utf-8')
    environment['TF_DATA_DIR'] = str(pathlib.Path(directory) / 'terraform-data')
    for name in ('variables.tf', 'locals.tf'):
        shutil.copy2(terraform_root / name, pathlib.Path(directory) / name)

    def evaluate(inputs):
        path = pathlib.Path(directory) / 'input.tfvars.json'
        path.write_text(json.dumps(inputs), encoding='utf-8')
        process = subprocess.run(['terraform', 'console', '-no-color', '-var-file=' + str(path)], cwd=directory, input='jsonencode({targets=local.p13_targets, policies=local.policy_documents, arns=local.deterministic_arns})\n', capture_output=True, text=True, env=environment, timeout=30)
        if process.returncode or 'Error:' in process.stderr:
            return (None, process.stderr)
        return (json.loads(json.loads(process.stdout)), process.stderr)
    base_input = json.loads((terraform_root / 'examples/v0-only.tfvars.json').read_text())
    overlap_input = json.loads((terraform_root / 'examples/v0-serving-v1-preparing.tfvars.json').read_text())
    base, diagnostic = evaluate(base_input)
    check('v0 expression evaluation', base is not None)
    overlap, diagnostic = evaluate(overlap_input)
    check('overlap expression evaluation', overlap is not None)
    if base is None or overlap is None:
        raise RuntimeError(diagnostic)
    check('5 and 10 stable resource keys', len(base['targets']) == 5 and len(overlap['targets']) == 10)
    for key, target in base['targets'].items():
        check('unchanged V0 mapping ' + key, overlap['targets'].get(key) == target)
    fixed = ['chunkId', 'embeddingConfigRevision', 'embeddingModel', 'metadataSchema', 'runId', 'textHash', 'textS3Uri']
    fields = {'schemaVersion', 'releaseId', 'logicalIndex', 'bucket', 'indexName', 'dataType', 'dimension', 'distanceMetric', 'nonFilterableMetadataKeys', 'metadataSchema', 'embeddingModel', 'embeddingConfigRevision', 'generation', 'modelFingerprint', 'declaredMode'}
    for key, target in overlap['targets'].items():
        binding_input = target['binding_input']
        check('exact v2 fields ' + key, set(binding_input) == fields)
        check('metadata key order ' + key, binding_input['nonFilterableMetadataKeys'] == fixed)
        check('binding locator ' + key, target['binding']['key'] == overlap_input['semantic_context_prefix'] + '/vector-index-bindings/v2/bucket=' + binding_input['bucket'] + '/index=' + binding_input['indexName'] + '/binding.json')
    policies = overlap['policies']
    identity_documents = {key: value['document'] for key, value in policies['identity_policies'].items()}
    binding_bucket_policy = policies['bucket_policy']['document']
    publisher = overlap_input['role_arns']['publisher']
    loader = overlap_input['role_arns']['loader']
    runtime = overlap_input['role_arns']['runtime_reader']
    index0 = overlap['targets']['v0/researcher-profile-v1']['index_arn']
    index1 = overlap['targets']['v1/researcher-profile-v1']['index_arn']
    binding = 'arn:aws:s3:::' + overlap_input['semantic_context_bucket_name'] + '/' + overlap['targets']['v1/researcher-profile-v1']['binding']['key']
    check('loader PutVectors V1', is_allowed([identity_documents['loader']], 's3vectors:PutVectors', index1, {}))
    check('loader rejects PutVectors V0', not is_allowed([identity_documents['loader']], 's3vectors:PutVectors', index0, {}))
    extra = {'Statement': [{'Effect': 'Allow', 'Action': ['s3vectors:PutVectors'], 'Resource': ['*']}]}
    check('loader V0 deny survives additive allow', not is_allowed([identity_documents['loader'], extra], 's3vectors:PutVectors', index0, {}))
    check('runtime QueryVectors V0', is_allowed([identity_documents['runtime_reader']], 's3vectors:QueryVectors', index0, {}))
    check('runtime GetVectors V0', is_allowed([identity_documents['runtime_reader']], 's3vectors:GetVectors', index0, {}))
    check('runtime rejects QueryVectors V1', not is_allowed([identity_documents['runtime_reader']], 's3vectors:QueryVectors', index1, {}))
    check('runtime rejects PutVectors', not is_allowed([identity_documents['runtime_reader'], extra], 's3vectors:PutVectors', index0, {}))
    context = {'aws:PrincipalArn': publisher, 's3:if-none-match': '*'}
    check('publisher conditional PutObject', is_allowed([identity_documents['publisher'], binding_bucket_policy], 's3:PutObject', binding, context))
    for header in (None, 'anything', '**'):
        request_context = {'aws:PrincipalArn': publisher}
        if header is not None:
            request_context['s3:if-none-match'] = header
        check('publisher wrong/missing header ' + str(header), not is_allowed([identity_documents['publisher'], binding_bucket_policy], 's3:PutObject', binding, request_context))
    broad = {'Statement': [{'Effect': 'Allow', 'Action': ['s3:PutObject', 's3:DeleteObject', 's3:DeleteObjectVersion'], 'Resource': ['*']}]}
    check('bucket deny missing header despite additive allow', not is_allowed([broad, binding_bucket_policy], 's3:PutObject', binding, {'aws:PrincipalArn': publisher}))
    for principal in (publisher, loader, runtime):
        for action in ('s3:DeleteObject', 's3:DeleteObjectVersion'):
            check('binding delete denied ' + principal.rsplit('/', 1)[-1] + ' ' + action, not is_allowed([broad, binding_bucket_policy], action, binding, {'aws:PrincipalArn': principal}))
    check('nonpublisher rejected despite correct header', not is_allowed([broad, binding_bucket_policy], 's3:PutObject', binding, {'aws:PrincipalArn': loader, 's3:if-none-match': '*'}))
    outside = 'arn:aws:s3:::' + overlap_input['semantic_context_bucket_name'] + '/outside-binding.txt'
    check('binding policy leaves other prefixes alone', is_allowed([broad, binding_bucket_policy], 's3:PutObject', outside, {'aws:PrincipalArn': loader}))
    bad_inputs = []
    invalid_input = copy.deepcopy(overlap_input)
    invalid_input['load_release_id'] = 'absent'
    bad_inputs.append(('unknown load release', invalid_input))
    invalid_input = copy.deepcopy(overlap_input)
    invalid_input['semantic_context_prefix'] = 'unsafe/*'
    bad_inputs.append(('wildcard prefix', invalid_input))
    invalid_input = copy.deepcopy(overlap_input)
    invalid_input['semantic_context_prefix'] = '../binding'
    bad_inputs.append(('traversal prefix', invalid_input))
    invalid_input = copy.deepcopy(overlap_input)
    invalid_input['releases']['v1']['indexes']['researcher-profile-v1']['physical_name'] = invalid_input['releases']['v0']['indexes']['researcher-profile-v1']['physical_name']
    bad_inputs.append(('duplicate physical names', invalid_input))
    for name, invalid_input in bad_inputs:
        result, diagnostic = evaluate(invalid_input)
        check('validation rejects ' + name, result is None)
    valid_input = copy.deepcopy(overlap_input)
    abstract = valid_input['releases']['v1']['indexes']['paper-abstract-v1']
    abstract['dimension'] = 16
    abstract['distance_metric'] = 'euclidean'
    abstract['embedding_model'] = 'adv-model-"q"\\v1'
    result, diagnostic = evaluate(valid_input)
    check('heterogeneous per-index model and definition accepted', result is not None)
    if result is not None:
        check('abstract definition uses independent dimension', result['targets']['v1/paper-abstract-v1']['expected_definition']['dimension'] == 16)
        check('profile definition retains original dimension', result['targets']['v1/researcher-profile-v1']['expected_definition']['dimension'] == 8)
        check('quoted model reaches P13 unchanged', result['targets']['v1/paper-abstract-v1']['binding_input']['embeddingModel'] == abstract['embedding_model'])
    for name, token, valid in [('257 ASCII model', 'x' * 257, True), ('512 ASCII model', 'x' * 512, True), ('513 ASCII model', 'x' * 513, False), ('256 supplementary code points', '🚀' * 256, True), ('257 supplementary code points', '🚀' * 257, False), ('Unicode nonbreaking space', 'model\xa0name', False), ('control character', 'model\tname', False)]:
        variant = copy.deepcopy(overlap_input)
        variant['releases']['v1']['indexes']['paper-abstract-v1']['embedding_model'] = token
        result, diagnostic = evaluate(variant)
        check('P7 model bound ' + name, (result is not None) == valid)
    variant = copy.deepcopy(overlap_input)
    variant['role_arns']['loader'] = 'arn:aws:iam::111122223333:role/course/p12/example-sc-loader'
    result, diagnostic = evaluate(variant)
    check('existing IAM role path accepted', result is not None)
    if result is not None:
        check('inline attachment derives role basename', result['policies']['identity_policies']['loader']['role_name'] == 'example-sc-loader')
    variant = copy.deepcopy(overlap_input)
    variant['releases']['v1']['indexes']['paper-abstract-v1']['model_fingerprint'] = 'invalid'
    result, diagnostic = evaluate(variant)
    check('invalid model fingerprint rejected', result is None)
    for key, entry in identity_documents.items():
        check('inline policy fits standalone 10240-byte cap ' + key, len(json.dumps(entry, separators=(',', ':'))) <= 10240)
    check('binding policy fits 20-KiB cap', len(json.dumps(binding_bucket_policy, separators=(',', ':'))) <= 20480)
    variant = copy.deepcopy(overlap_input)
    variant["role_arns"]["publisher"] = "arn:aws:iam::111122223333:role/course/p12/example-sc-publisher"
    result, diagnostic = evaluate(variant)
    check("publisher role path accepted", result is not None)
    if result is not None:
        role_document = result["policies"]["identity_policies"]["publisher"]["document"]
        resource_policy = result["policies"]["bucket_policy"]["document"]
        full_context = {"aws:PrincipalArn": variant["role_arns"]["publisher"], "s3:if-none-match": "*"}
        check("full publisher ARN accepted", is_allowed([role_document, resource_policy], "s3:PutObject", binding, full_context))
        alias_context = {"aws:PrincipalArn": overlap_input["role_arns"]["publisher"], "s3:if-none-match": "*"}
        check("pathless publisher alias rejected", not is_allowed([broad, resource_policy], "s3:PutObject", binding, alias_context))
    variant = copy.deepcopy(overlap_input)
    variant["role_arns"]["loader"] = "arn:aws:iam::111122223333:role/course$*?/p12/example-sc-loader"
    result, diagnostic = evaluate(variant)
    check("printable IAM path accepted literally", result is not None)
    for key, target in overlap["targets"].items():
        expected_relative = "vector-index-bindings/v2/bucket=" + target["vector_bucket"] + "/index=" + target["index_name"] + "/binding.json"
        check("P7 zone-relative binding key " + key, target["binding"]["relative_key"] == expected_relative)
    for scenario, evaluated in (("v0-only", base), ("v0-serving-v1-preparing", overlap)):
        preview = json.loads((terraform_root / "examples" / (scenario + ".output.preview.json")).read_text())
        check("output preview matches HCL " + scenario, preview == evaluated["targets"])
    print('STATIC CHECKS: ' + str(sum((ok for _, ok in checks))) + '/' + str(len(checks)) + ' passed')
    for name, ok in checks:
        if not ok:
            print('FAIL: ' + name)
    if not all((ok for _, ok in checks)):
        raise SystemExit(1)
