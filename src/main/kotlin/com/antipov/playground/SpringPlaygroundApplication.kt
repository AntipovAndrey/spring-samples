package com.antipov.playground

import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication
import org.springframework.jdbc.core.RowCallbackHandler
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import java.util.concurrent.CountDownLatch
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors

@SpringBootApplication
class SpringPlaygroundApplication

fun main(args: Array<String>) {
  runApplication<SpringPlaygroundApplication>(*args)
}

@Component
class Runner(
  private val simpleEntityRepository: SimpleEntityRepository,
  private val txHelper: TxHelper,
  private val pgAdvisoryXactLock: PGAdvisoryXactLock,
) : ApplicationRunner {

  override fun run(args: ApplicationArguments?) {
    val workers = 10
    val pool = Executors.newFixedThreadPool(workers)
    val startBarrier = CyclicBarrier(workers)
    val doneLatch = CountDownLatch(workers)

    repeat(workers) {
      pool.submit {
        try {
          startBarrier.await()
          txHelper.inTransaction {
            doWork()

            Thread.sleep(200)
          }
        } catch (e: Exception) {
          println("Error:  ${e.cause?.javaClass?.simpleName} ${e.message}, ex class")
        } finally {
          doneLatch.countDown()
        }
      }
    }
    doneLatch.await(10, java.util.concurrent.TimeUnit.SECONDS)
    println("Shutdown pool")
    pool.shutdown()
  }

  private fun doWork() {
    simpleEntityRepository.saveAndFlush(SimpleEntity())
    pgAdvisoryXactLock.lock(1, 1, lockTimeoutMs = 2_000)
    println("Total ${simpleEntityRepository.count()}")
  }
}

/////

@Component
class TxHelper {
  @Transactional
  fun inTransaction(block: () -> Unit) = block()
}

@Component
class PGAdvisoryXactLock(
  private val jdbc: NamedParameterJdbcTemplate,
) {

  /**
   * Locks the (k1,k2): other transactions will wait to acquire the lock.
   * The lock is released when the transaction is committed or rolled back.
   *
   * The timeout is set before acquiring the lock, for the current transaction.
   *
   *  !!!  Call outside tx: NO EFFECT; no exception is thrown.
   *
   * Exceptions:
   * timeout:
   *    StatementCallback; uncategorized SQLException for SQL [select pg_advisory_xact_lock(1, 1)]; SQL state [55P03]; error code [0]; ERROR: canceling statement due to lock timeout
   *    exception class: org.springframework.jdbc.UncategorizedSQLException
   *    exception cause: org.postgresql.util.PSQLException
   */
  fun lock(
    k1: Int,
    k2: Int,
    lockTimeoutMs: Long,
  ) {
    jdbc.query(
      "select set_config('lock_timeout', :ms, true)", // true: for current tx
      mapOf("ms" to "${lockTimeoutMs}ms"),
      RowCallbackHandler { /*no op*/ }
    )
    jdbc.query(
      "select pg_advisory_xact_lock(:k1, :k2)",
      mapOf("k1" to k1, "k2" to k2),
      RowCallbackHandler { /*no op*/ }
    )
  }
}
