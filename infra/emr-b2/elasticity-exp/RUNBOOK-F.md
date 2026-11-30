# Runbook: failure-and-recovery run `failure-20261130-01` (manifest `experiments/manifests/failure-f-20261130.yaml`)

Every command is typed by the owner; nothing here is run by an agent. One cluster of three nodes (primary, core, one task) with the Hadoop `pi` load running, then ONE task node is terminated and the recovery is watched. Time needed: about 70 to 80 minutes. Estimated cost: a few dollars at most (the real figure comes from Cost Explorer). Do not change a parameter of the manifest during the run.

Lessons from the elasticity run of 2026-11-29 that this runbook applies: the EC2 vCPU quota is 16 (four `m5.xlarge` nodes use all of it), so this run keeps three nodes and does not resize; the AWS CLI has no `list-instance-groups` command, and `list-instances` accepts the states AWAITING_FULFILLMENT, PROVISIONING, BOOTSTRAPPING, RUNNING and TERMINATED only; the dashboard is deleted by the teardown, so take its screenshot first.

Work in one terminal (T3). Keep `bash /home/namkhanh/work/token-watch.sh` running in a second terminal (T4). It refreshes the temporary credentials; it does not extend the `aws login` session. Before the apply, before the failure and before the teardown run `bash /home/namkhanh/work/aws-token-check.sh`; if it prints NO VALID CREDENTIALS or EXPIRED, run `unset AWS_PROFILE; aws login --profile scholarchain-ohio`, wait until it ends, and continue.

## 0. Pre-checks
```bash
export AWS_PROFILE=scholarchain-ohio-cp AWS_REGION=us-east-2
bash /home/namkhanh/work/aws-token-check.sh
aws emr list-clusters --active --query 'Clusters[].[Id,Name,Status.State]' --output text
aws ec2 describe-vpc-endpoints --filters Name=tag-key,Values=scholarchain:demo-run-id --query 'VpcEndpoints[].[VpcEndpointId,State]' --output text
```
Both lists must print nothing. If either prints something, stop.

## 1. New working directory and plan (new run id, new state)
```bash
OLD=/home/namkhanh/work/elasticity-plan-1795991128
REPO=/home/namkhanh/work/push-20261129/repo
W=/home/namkhanh/work/failure-plan-$(date +%s); mkdir "$W" && echo "$W"
cp "$REPO"/infra/emr-b2/elasticity-exp/*.tf "$W"/
cp -r "$OLD"/.terraform "$OLD"/.terraform.lock.hcl "$W"/
sed 's/elasticity-20261130-01/failure-20261130-01/' "$OLD"/elasticity.auto.tfvars > "$W"/failure.auto.tfvars
cp "$REPO"/load-tests/emr-yarn-load-step.json "$W"/load-step.json
cd "$W"
export TF_VAR_account_id=$(aws sts get-caller-identity --query Account --output text)
terraform plan -input=false -out=f.tfplan | tail -12
terraform show f.tfplan | grep -c 123456789012
grep -c failure-20261130-01 failure.auto.tfvars
```
Expected: `Plan: 11 to add, 0 to change, 0 to destroy.`, then `0`, then `1`. Send the plan summary to the orchestrator before applying. The state of the earlier run stays in its own directory and is not touched.

## 2. Apply (about 10 minutes until the cluster is ready)
```bash
terraform apply f.tfplan 2>&1 | tee apply.log | tail -15
export CID=$(terraform output -raw cluster_id) IG=$(terraform output -raw task_instance_group_id)
echo "CID=$CID IG=$IG"; date -u +%Y-%m-%dT%H:%M:%SZ | tee START.txt
for i in $(seq 1 90); do s=$(aws emr describe-cluster --cluster-id $CID --query Cluster.Status.State --output text); echo "$(date -u +%T) cluster=$s"; [ "$s" != STARTING ] && break; sleep 20; done
```
Expected: `11 added`, then `cluster=WAITING`. If the apply fails or the cluster ends in TERMINATED_WITH_ERRORS, that is a result: keep `apply.log`, go to step 7, and send the last 30 lines.

## 3. Phase A: baseline with load (hold 10 minutes)
```bash
aws emr add-steps --cluster-id $CID --steps file://load-step.json --query StepIds --output text | tee STEP.txt
date -u +%Y-%m-%dT%H:%M:%SZ | tee A-start.txt
aws emr list-instances --cluster-id $CID --instance-states RUNNING --query 'Instances[].[InstanceGroupId,Ec2InstanceId,InstanceType,Status.State]' --output text
```
Expected: three nodes RUNNING. After two minutes check `aws emr describe-step --cluster-id $CID --step-id $(cat STEP.txt) --query Step.Status.State --output text` (expect RUNNING). Hold until 10 minutes after `A-start.txt`.

## 4. Phase F: terminate the one task node and watch (about 20 minutes)
Find the task node (only the task node; never the primary or the core):
```bash
bash /home/namkhanh/work/aws-token-check.sh
aws emr list-instances --cluster-id $CID --instance-group-types TASK --instance-states RUNNING --query 'Instances[].[Ec2InstanceId,Status.State]' --output text | tee F-target.txt
```
It must list exactly one line. Replace `i-XXXXXXXXXXXXXXXXX` below with that id:
```bash
date -u +%Y-%m-%dT%H:%M:%SZ | tee F-start.txt
aws ec2 terminate-instances --instance-ids i-XXXXXXXXXXXXXXXXX --query 'TerminatingInstances[].[InstanceId,CurrentState.Name]' --output text
for i in $(seq 1 45); do a=$(aws emr list-instances --cluster-id $CID --instance-group-types TASK --instance-states AWAITING_FULFILLMENT PROVISIONING BOOTSTRAPPING RUNNING --query 'length(Instances)' --output text); r=$(aws emr list-instances --cluster-id $CID --instance-group-types TASK --instance-states RUNNING --query 'length(Instances)' --output text); st=$(aws emr describe-step --cluster-id $CID --step-id $(cat STEP.txt) --query Step.Status.State --output text); echo "$(date -u +%FT%TZ) task_active=$a task_running=$r step=$st" | tee -a F-poll.log; sleep 20; done
aws emr list-instances --cluster-id $CID --instance-group-types TASK --query 'Instances[].[Ec2InstanceId,Status.State,Status.StateChangeReason.Code,Status.StateChangeReason.Message]' --output text | tee F-final-instances.txt
```
If the terminate call is denied, that is a result: send the exact error and go to step 5. The loop ends by itself after 45 rounds (about 20 minutes). Do not retry the termination and do not press Ctrl+C early; if you do, say so. Send the output.

## 5. Stop the load (wait for the real end of the step)
```bash
aws emr cancel-steps --cluster-id $CID --step-ids $(cat STEP.txt) --step-cancellation-option SEND_INTERRUPT --query 'CancelStepsInfoList[].[StepId,Status,Reason]' --output text
until case "$(aws emr describe-step --cluster-id $CID --step-id $(cat STEP.txt) --query Step.Status.State --output text)" in RUNNING|PENDING|CANCEL_PENDING) false;; *) true;; esac; do sleep 15; done
aws emr describe-step --cluster-id $CID --step-id $(cat STEP.txt) --query Step.Status.State --output text
```

## 6. Collect the evidence (read only), then the offline summary and plot
```bash
bash /home/namkhanh/work/aws-token-check.sh
date -u +%Y-%m-%dT%H:%M:%SZ | tee END.txt
sleep 330
E=/home/namkhanh/work/failure-evidence-20261130
bash "$REPO"/infra/emr-b2/elasticity-exp/collect-evidence.sh $E $CID "$(cat START.txt)" "$(date -u +%Y-%m-%dT%H:%M:%SZ)"
cp START.txt A-start.txt F-start.txt END.txt STEP.txt F-target.txt F-poll.log F-final-instances.txt apply.log $E/
( cd $E && sha256sum * > SHA256SUMS.txt && wc -l SHA256SUMS.txt )
python3 -I "$REPO"/infra/emr-b2/elasticity-exp/summarize-evidence.py $E
```
Wait 10 minutes after `END.txt`, then collect once more into a second folder (the later 5-minute points), without editing the first:
```bash
E2=/home/namkhanh/work/failure-evidence-20261130-late
date -u +%Y-%m-%dT%H:%M:%SZ | tee LATE-collect.txt
bash "$REPO"/infra/emr-b2/elasticity-exp/collect-evidence.sh $E2 $CID "$(cat START.txt)" "$(date -u +%Y-%m-%dT%H:%M:%SZ)"
cp LATE-collect.txt $E2/
( cd $E2 && sha256sum * > SHA256SUMS.txt && wc -l SHA256SUMS.txt )
```
Open the CloudWatch dashboard `scholarchain-elasticity-failure-20261130-01`, range from 10 minutes before `START.txt` to now, UTC, and take a screenshot BEFORE the teardown (the teardown deletes the dashboard). Hide the account number if it shows.

## 7. Teardown (always, also after a failure)
```bash
bash /home/namkhanh/work/aws-token-check.sh    # log in again first if it is not clearly valid
terraform plan -destroy -input=false -out=d.tfplan | tail -25
terraform show -no-color d.tfplan | grep -E '^  # .* will be destroyed'
terraform show d.tfplan | grep -c 123456789012
```
Expected: `0 to add, 0 to change, 11 to destroy` (fewer if the cluster already stopped itself; read the list), only the dashboard, the cluster, the task group, the endpoint security group and its two rules and the five interface endpoints (`ec2`, `elasticmapreduce`, `logs`, `monitoring`, `sts`), and `0` placeholders. If the list names anything else, stop. Send the output to the orchestrator before applying it. Then:
```bash
terraform apply d.tfplan | tail -8
aws emr list-clusters --active --query 'Clusters[].[Id,Name,Status.State]' --output text
aws ec2 describe-vpc-endpoints --filters Name=tag-key,Values=scholarchain:demo-run-id --query 'VpcEndpoints[].VpcEndpointId' --output text
bash /home/namkhanh/work/p3-live/scripts/ohio-inventory.sh /home/namkhanh/work/inventory-after-failure-20261130.txt after-failure
```
Both lists must be empty. Send the orchestrator the evidence folders, the screenshot location, the plan summaries and the terminal output; it stores the evidence under `docs/evidence/failure-20261130/` and writes the result, including what the run does not show.
