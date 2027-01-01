package org.example.market.exception

import org.example.common.exception.InfrastructureException

open class MarketException(message: String, cause: Throwable) : InfrastructureException(message, cause)
