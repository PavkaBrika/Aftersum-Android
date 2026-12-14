package repository

import com.breckneck.deptbook.data.storage.HumanStorage
import com.breckneck.deptbook.domain.model.CardMode
import com.breckneck.deptbook.domain.model.HumanDomain
import com.breckneck.deptbook.domain.model.JournalEntry
import com.breckneck.deptbook.domain.repository.HumanRepository
import entity.Human
import entity.JournalEntryData
import entity.toEntity
import java.math.BigDecimal

class HumanRepositoryImpl(private val humanStorage: HumanStorage) : HumanRepository {
    override fun getHuman(id: Int) = humanStorage.getHuman(id)?.toDomain()

    override fun getAllHumans() = humanStorage.getAllHumans().map(Human::toDomain)

    override fun replaceAllHumans(humanList: List<HumanDomain>) =
        humanStorage.replaceAllHumans(humanList.map(HumanDomain::toEntity))

    override fun getPositiveHumans() = humanStorage.getPositiveHumans().map(Human::toDomain)

    override fun getNegativeHumans() = humanStorage.getNegativeHumans().map(Human::toDomain)

    override fun insertHuman(humanDomain: HumanDomain) = humanStorage.insertHuman(humanDomain.toEntity())

    override fun getLastHumanId() = humanStorage.getLastHumanId()

    override fun addSum(humanId: Int, sum: BigDecimal) = humanStorage.addSum(humanId, sum)

    override fun getAllDebtsSum(currency: String) = humanStorage.getAllDebtsSum(currency)

    override fun getHumanSumDebt(humanId: Int) = humanStorage.getHumanSumDebtUseCase(humanId)

    override fun deleteHuman(id: Int) = humanStorage.deleteHumanById(id)

    override fun updateHuman(human: HumanDomain) = humanStorage.updateHuman(human.toEntity())

    override fun setCardMode(id: Int, mode: CardMode) = humanStorage.setCardMode(id, mode.name)

    override fun getJournalEntries(humanId: Int) = humanStorage.getJournalEntries(humanId).map(JournalEntryData::toDomain)

    override fun getJournalTotals() = humanStorage.getJournalTotals()

    override fun saveJournalEntry(entry: JournalEntry) = humanStorage.saveJournalEntry(entry.toEntity())

    override fun deleteJournalEntry(humanId: Int, id: Int, requestId: String): Boolean =
        humanStorage.deleteJournalEntry(humanId, id, requestId)
}
