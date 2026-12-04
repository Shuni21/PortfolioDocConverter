package ru.pdc.app

import ru.pdc.app.convert.PortfolioProcessor

/**
 * Данные, передаваемые между экранами формы, конвертации и результата.
 */
object Session {

    var group: String = ""
    var fio: String = ""
    var inputs: List<PortfolioProcessor.Input> = emptyList()
    var result: PortfolioProcessor.Result? = null

    fun reset() {
        group = ""
        fio = ""
        inputs = emptyList()
        result = null
    }
}
