package org.example.market.catalog.application.exception

import org.example.market.exception.MarketException

class MarketPersistException(message: String, cause: Throwable) : MarketException(message, cause)
