#!/usr/bin/env bash

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"

cd "${PROJECT_ROOT}"
sbt assembly

JAR_PATH="${PROJECT_ROOT}/target/scala-2.12/spark-jobs-assembly-0.1.0-SNAPSHOT.jar"

SPARK_MASTER=local[*] \
SPARK_DEPLOY_MODE=client \
  "${PROJECT_ROOT}/scripts/submit.sh" "$JAR_PATH" "$@"
