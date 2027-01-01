package org.example.market.catalog.adapter.`in`.web

import org.example.market.catalog.adapter.`in`.web.dto.MarketResponse
import org.example.market.catalog.application.port.`in`.MarketQueryUseCase
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController

@RestController
class MarketController(private val marketQueryUseCase: MarketQueryUseCase) {

    @GetMapping("\${api-path.market.markets}")
    fun getMarkets(): ResponseEntity<List<MarketResponse>> =
        ResponseEntity.ok(marketQueryUseCase.getMarkets().map { MarketResponse.from(it) })
}
