package com.company

import com.company.core.Logging
import com.company.jobs.{PurchaseEventsCleanJob, SparkJob, TestSparkConnectionJob, UserRfmJob}

object Main extends Logging {
  private val jobRegistry: Map[String, SparkJob] =
    Seq(
      new UserRfmJob,
      new PurchaseEventsCleanJob,
      new TestSparkConnectionJob
    ).map(job => job.name -> job).toMap

  def main(args: Array[String]): Unit = {
    if (args.isEmpty || args.contains("--help")) {
      printUsage()
      return
    }

    val jobName = args.head
    jobRegistry.get(jobName) match {
      case Some(job) => 
        println(s"Running job '$jobName'")
        job.run(args.drop(1))
      case None =>
        logger.error(s"Unknown job '$jobName'.")
        printUsage()
        sys.exit(1)
    }
  }

  private def printUsage(): Unit = {
    println("Usage: spark-submit ... <job-name> [job-args]\n")
    println("Available jobs:")
    jobRegistry.values.foreach { job =>
      println(f"  ${job.name}%-15s ${job.description}")
    }
  }
}
