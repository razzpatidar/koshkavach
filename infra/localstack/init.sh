#!/bin/sh
set -eu
awslocal cloudformation deploy \
  --stack-name "${KAVACH_RESOURCE_PREFIX:-koshkavach}" \
  --template-file /opt/koshkavach/resources.yaml \
  --parameter-overrides "ResourcePrefix=${KAVACH_RESOURCE_PREFIX:-koshkavach}" \
  --capabilities CAPABILITY_IAM \
  --no-fail-on-empty-changeset
