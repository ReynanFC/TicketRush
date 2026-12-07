package com.reynanfc.ticketrush.order.fakes

import com.reynanfc.ticketrush.order.application.port.out.TransactionRunner

/** Fake [TransactionRunner]: runs the block right away and counts how many transactions were opened. */
class RecordingTransactionRunner : TransactionRunner {

    var transactions = 0
        private set

    override fun inTransaction(block: () -> Unit) {
        transactions++
        block()
    }
}
