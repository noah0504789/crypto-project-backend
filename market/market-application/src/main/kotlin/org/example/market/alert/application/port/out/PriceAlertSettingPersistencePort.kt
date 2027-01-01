package org.example.market.alert.application.port.out

import org.example.market.alert.application.service.result.MyPriceAlertSettingResult
import org.example.market.alert.domain.model.PriceAlertSetting
import java.math.BigDecimal
import java.util.UUID

interface PriceAlertSettingPersistencePort {

    /** 활성 종목의 내 설정만 종목 코드와 함께 한 번에 읽는다(꺼진 알림 포함). */
    fun findMySettings(userPublicId: UUID): List<MyPriceAlertSettingResult>

    fun findReceiverIds(marketCode: String, targetChangeRate: BigDecimal): List<UUID>

    fun findEnabledMarketIdsByCodes(codes: Set<String>): Map<String, Long>

    /** 종목 코드로 내 설정을 찾는다. 비활성 종목의 설정도 포함한다(삭제용). */
    fun findSettingsByCodes(userPublicId: UUID, codes: Set<String>): Map<String, PriceAlertSetting>

    /** 이미 아는 종목 ID 로 내 설정을 찾아 종목 ID 별로 돌려준다(종목 조인 없음). */
    fun findSettingsByMarketIds(userPublicId: UUID, marketIds: Set<Long>): Map<Long, PriceAlertSetting>

    fun saveAll(settings: List<PriceAlertSetting>)

    fun deleteAllByIds(ids: List<Long>)
}
