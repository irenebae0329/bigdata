#!/usr/bin/env bash

set -euo pipefail

usage() {
  cat <<'EOF'
Usage: submit-remote.sh [--skip-build] [--jar-path <path>] [--help] <job-name> [job-args...]

Environment overrides:
  REMOTE_HOST             Remote SSH host (default: 39.102.146.79)
  REMOTE_USER             Remote SSH user (default: root)
  REMOTE_PASSWORD         SSH password (requires sshpass to be installed)
  REMOTE_SSH_IDENTITY     Path to SSH private key
  REMOTE_SSH_OPTS         Extra options appended to ssh/scp (e.g. "-o StrictHostKeyChecking=no")
  REMOTE_BASE_DIR         Base directory on remote host (default: /opt/spark-jobs)
  REMOTE_SPARK_HOME       SPARK_HOME on remote host (used to locate spark-submit)
  REMOTE_SPARK_SUBMIT     Override spark-submit executable (default: spark-submit or REMOTE_SPARK_HOME/bin/spark-submit)
  REMOTE_SPARK_MASTER     Value passed to --master (default: yarn)
  REMOTE_SPARK_DEPLOY_MODE Value passed to --deploy-mode (default: cluster)

This script will optionally build the fat jar, upload it and required config
files to the remote host, and trigger spark-submit on that host.
EOF
}

SKIP_BUILD=false
CUSTOM_JAR_PATH=""

while [[ $# -gt 0 ]]; do
  case "$1" in
    --skip-build)
      SKIP_BUILD=true
      shift
      ;;
    --jar-path)
      if [[ $# -lt 2 ]]; then
        echo "Error: --jar-path requires an argument" >&2
        exit 1
      fi
      CUSTOM_JAR_PATH=$2
      shift 2
      ;;
    -h|--help)
      usage
      exit 0
      ;;
    --)
      shift
      break
      ;;
    -*)
      echo "Unknown option: $1" >&2
      usage
      exit 1
      ;;
    *)
      break
      ;;
  esac
done

if [[ $# -lt 1 ]]; then
  usage
  exit 1
fi

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"

if [[ "${SKIP_BUILD}" != "true" ]]; then
  echo "Building assembly jar via sbt assembly..."
  (cd "${PROJECT_ROOT}" && sbt assembly)
fi

JAR_PATH="${CUSTOM_JAR_PATH:-${PROJECT_ROOT}/target/scala-2.12/spark-jobs-assembly-0.1.0-SNAPSHOT.jar}"

if [[ ! -f "${JAR_PATH}" ]]; then
  echo "Jar not found at ${JAR_PATH}" >&2
  exit 1
fi

REMOTE_HOST="${REMOTE_HOST:-39.102.146.79}"
REMOTE_USER="${REMOTE_USER:-root}"
REMOTE_BASE_DIR="${REMOTE_BASE_DIR:-/opt/spark-jobs}"
REMOTE_JAR_DIR="${REMOTE_BASE_DIR}/artifacts"
REMOTE_CONF_DIR="${REMOTE_BASE_DIR}/conf"
REMOTE_JAR_PATH="${REMOTE_JAR_DIR}/$(basename "${JAR_PATH}")"

REMOTE_HDFS_CONFIG_PATH="${REMOTE_HDFS_CONFIG_PATH:-hdfs:///user/application.conf}"

REMOTE_SPARK_MASTER="${REMOTE_SPARK_MASTER:-${SPARK_MASTER:-yarn}}"
REMOTE_SPARK_DEPLOY_MODE="${REMOTE_SPARK_DEPLOY_MODE:-${SPARK_DEPLOY_MODE:-cluster}}"

if [[ -n "${REMOTE_SPARK_HOME:-}" ]]; then
  REMOTE_SPARK_SUBMIT_CMD="${REMOTE_SPARK_HOME}/bin/spark-submit"
else
  REMOTE_SPARK_SUBMIT_CMD="${REMOTE_SPARK_SUBMIT:-spark-submit}"
fi

REMOTE_PASSWORD="${REMOTE_PASSWORD:-}"
REMOTE_SSH_IDENTITY="${REMOTE_SSH_IDENTITY:-}"
REMOTE_SSH_OPTS="${REMOTE_SSH_OPTS:-}"

SCP_BASE=(scp)
SSH_BASE=(ssh)

if [[ -n "${REMOTE_PASSWORD}" ]]; then
  if ! command -v sshpass >/dev/null 2>&1; then
    echo "sshpass is required when REMOTE_PASSWORD is set" >&2
    exit 1
  fi
  SCP_BASE=(sshpass -p "${REMOTE_PASSWORD}" scp)
  SSH_BASE=(sshpass -p "${REMOTE_PASSWORD}" ssh)
fi

if [[ -n "${REMOTE_SSH_IDENTITY}" ]]; then
  SCP_BASE+=(-i "${REMOTE_SSH_IDENTITY}")
  SSH_BASE+=(-i "${REMOTE_SSH_IDENTITY}")
fi

if [[ -n "${REMOTE_SSH_OPTS}" ]]; then
  # shellcheck disable=SC2206
  EXTRA_SSH_OPTS=(${REMOTE_SSH_OPTS})
  SCP_BASE+=("${EXTRA_SSH_OPTS[@]}")
  SSH_BASE+=("${EXTRA_SSH_OPTS[@]}")
fi

REMOTE_ADDRESS="${REMOTE_USER}@${REMOTE_HOST}"
SSH_CMD=("${SSH_BASE[@]}" "${REMOTE_ADDRESS}")

echo "Ensuring remote directories exist at ${REMOTE_BASE_DIR}"
"${SSH_CMD[@]}" "mkdir -p '${REMOTE_JAR_DIR}' '${REMOTE_CONF_DIR}'"

copy_file() {
  local source_path="$1"
  local destination_path="$2"
  local scp_cmd=("${SCP_BASE[@]}")
  scp_cmd+=("${source_path}" "${REMOTE_ADDRESS}:${destination_path}")
  "${scp_cmd[@]}"
}

echo "Uploading jar to ${REMOTE_JAR_PATH}"
copy_file "${JAR_PATH}" "${REMOTE_JAR_PATH}"

CONFIG_FILES=(application.conf log4j2.xml)
for config_file in "${CONFIG_FILES[@]}"; do
  local_path="${PROJECT_ROOT}/conf/${config_file}"
  if [[ -f "${local_path}" ]]; then
    echo "Uploading config ${config_file} to ${REMOTE_CONF_DIR}/${config_file}"
    copy_file "${local_path}" "${REMOTE_CONF_DIR}/${config_file}"
  else
    echo "Warning: config file ${local_path} not found locally."
  fi
done

HDFS_CONF_DIR="$(dirname "${REMOTE_HDFS_CONFIG_PATH}")"
printf -v QUOTED_REMOTE_CONF '%q' "${REMOTE_CONF_DIR}/application.conf"
printf -v QUOTED_HDFS_CONF_DIR '%q' "${HDFS_CONF_DIR}"
printf -v QUOTED_HDFS_CONF_PATH '%q' "${REMOTE_HDFS_CONFIG_PATH}"

echo "Uploading application.conf from ${REMOTE_CONF_DIR}/application.conf to HDFS ${REMOTE_HDFS_CONFIG_PATH}"
"${SSH_CMD[@]}" "hdfs dfs -mkdir -p ${QUOTED_HDFS_CONF_DIR} && hdfs dfs -put -f ${QUOTED_REMOTE_CONF} ${QUOTED_HDFS_CONF_PATH}"

JOB_NAME="$1"
shift

REMOTE_ARGS=(
  "${REMOTE_SPARK_SUBMIT_CMD}"
  --class com.company.Main
  --master "${REMOTE_SPARK_MASTER}"
  --deploy-mode "${REMOTE_SPARK_DEPLOY_MODE}"
  # ====================================
  # 强制使用两台机器并行
  # ====================================
  --num-executors 1                 # 确保在你的 2G + 4G 两台服务器上都创建 executor
  --executor-cores 1                # 每个 executor 只占一个 core，这样才能分布到多个 worker
  --executor-memory 512m # 避免 OOM，同时支持更多 executor
  # ====================================
  # 大幅增加分区数量（保证多 executor 并行）
  # ====================================
  --conf "spark.default.parallelism=200"
  --conf "spark.sql.shuffle.partitions=200"
  # ====================================
  # 优化内存 & 避免 OOM
  # ====================================
  --conf "spark.serializer=org.apache.spark.serializer.KryoSerializer"
  --conf "spark.memory.offHeap.enabled=true"
  --conf "spark.memory.offHeap.size=512m"
  # ====================================  
  --conf "spark.driver.extraJavaOptions=-Dconfig.hdfs.path=${REMOTE_HDFS_CONFIG_PATH}"
  --conf "spark.executor.extraJavaOptions=-Dconfig.hdfs.path=${REMOTE_HDFS_CONFIG_PATH}"

  "${REMOTE_JAR_PATH}"
  "${JOB_NAME}"
)

if [[ $# -gt 0 ]]; then
  for arg in "$@"; do
    REMOTE_ARGS+=("$arg")
  done
fi

printf -v REMOTE_COMMAND '%q ' "${REMOTE_ARGS[@]}"
REMOTE_COMMAND="${REMOTE_COMMAND% }"

REMOTE_PREFIX="source ~/.bashrc >/dev/null 2>&1 || true; "
echo "REMOTE_PREFIX: ${REMOTE_PREFIX}"
if [[ -n "${REMOTE_SPARK_HOME:-}" ]]; then
  REMOTE_PREFIX+="export SPARK_HOME=${REMOTE_SPARK_HOME}; "
fi

echo "Executing spark-submit on remote host..."
"${SSH_CMD[@]}" "${REMOTE_PREFIX}set -euo pipefail; ${REMOTE_COMMAND}"

echo "Remote spark submit completed successfully."

