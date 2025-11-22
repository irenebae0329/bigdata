# spark-jobs

A Scala/Spark project for running batch jobs against Hive tables.

## Project Layout

- `build.sbt` — build definition with Spark/Hive dependencies
- `conf/` — runtime configuration (HOCON + Log4j2)
- `scripts/` — helper scripts for local and cluster execution
  - `submit.sh` — generic spark-submit wrapper for local/YARN clusters
  - `submit-remote.sh` — build, upload, and trigger spark-submit on a remote host
- `src/main/scala/com/company/` — application code
  - `Main.scala` — job dispatcher entrypoint
  - `core/` — shared utilities (Spark session, config, logging)
  - `jobs/` — individual Spark jobs
  - `models/` — data models mapping Hive schemas
- `docs/` — documentation such as the job catalog

## Getting Started

1. Install Java 8+ and [sbt](https://www.scala-sbt.org/).
2. Populate Hive tables using the DDLs in `hive_sql/`.
3. Configure environment variables as needed:
   - `SPARK_MASTER` (optional for cluster submit)
   - `SPARK_WAREHOUSE` (path to Hive warehouse)
   - `SNAPSHOT_DATE` (override default snapshot date)
4. Package the project:

   ```bash
   sbt package
   ```

5. Submit a job locally:

   ```bash
   ./scripts/test-local.sh user-rfm
   ```

6. Submit a smoke-test job against a remote Spark cluster:

   ```bash
   REMOTE_PASSWORD=2323232Asd ./scripts/submit-remote.sh test-job
   ```

   Override `REMOTE_HOST`, `REMOTE_USER`, or `REMOTE_SPARK_HOME` if your environment differs. See `./scripts/submit-remote.sh --help` for the full list of options.

## Remote Submission

`scripts/submit-remote.sh` automates the typical workflow for running jobs from a workstation:

- Builds the assembly jar (unless `--skip-build` is specified).
- Uploads the jar and configuration files to the remote host (defaults to `root@39.102.146.79`).
- Executes `spark-submit` on the remote host with the same entrypoint as local runs.

### Required setup

- Ensure the remote host can reach the Spark cluster and has `spark-submit` installed.
- Provide credentials via either SSH keys (`REMOTE_SSH_IDENTITY`) or a password (`REMOTE_PASSWORD`, requires `sshpass` locally).
- Optionally set `REMOTE_SPARK_HOME` to control which Spark installation is used.

## Adding New Jobs

1. Create a new class in `src/main/scala/com/company/jobs/` extending `SparkJob`.
2. Register the job in `Main.scala`'s `jobRegistry`.
3. Add job configuration under `app.jobs.<job-name>` in `conf/application.conf`.
4. Update `docs/job_catalog.md` with metadata.

## Logging

Log4j2 configuration lives in `conf/log4j2.xml`. Adjust log levels and appenders as necessary.
