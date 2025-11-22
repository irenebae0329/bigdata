#!/usr/bin/env bash

set -euo pipefail

if [[ $# -lt 2 ]]; then
  echo "Usage: $0 <jar-path> <job-name> [job-args...]"
  exit 1
fi

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"

JAR_PATH=$1
shift
JOB_NAME=$1
shift || true

: "${SPARK_HOME:?SPARK_HOME environment variable must be set}"

echo "SPARK_HOME: ${SPARK_HOME}"

${SPARK_HOME}/bin/spark-submit \
  --class com.company.Main \
  --master "${SPARK_MASTER:-yarn}" \
  --deploy-mode "${SPARK_DEPLOY_MODE:-cluster}" \
  --conf "spark.driver.extraJavaOptions=-Dconfig.file=${PROJECT_ROOT}/conf/application.conf" \
  --conf "spark.executor.extraJavaOptions=-Dconfig.file=${PROJECT_ROOT}/conf/application.conf" \
  "$JAR_PATH" \
  "$JOB_NAME" "$@"

echo "Spark submit completed"