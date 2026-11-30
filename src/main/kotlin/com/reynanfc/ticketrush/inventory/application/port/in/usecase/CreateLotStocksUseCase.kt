package com.reynanfc.ticketrush.inventory.application.port.`in`.usecase

import com.reynanfc.ticketrush.inventory.application.port.`in`.command.CreateLotStocksCommand

interface CreateLotStocksUseCase {

    fun create(command: CreateLotStocksCommand)
}
