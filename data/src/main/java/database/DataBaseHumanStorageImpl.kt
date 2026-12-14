package database

import android.content.Context
import com.breckneck.deptbook.data.storage.HumanStorage
import entity.Human
import entity.JournalEntryData
import java.math.BigDecimal

class DataBaseHumanStorageImpl(context: Context) : HumanStorage {
    private val db = AppDataBase(context)
    override fun getHuman(id: Int) = db.appDao().getHuman(id)

    override fun getAllHumans(): List<Human> {
        val humanList = db.appDao().getAllHuman()
        return humanList
    }

    override fun replaceAllHumans(humanList: List<Human>) {
        db.appDao().replaceAllHumans(humanList)
    }

    override fun getPositiveHumans(): List<Human> {
        val humanList = db.appDao().getPositiveHumans()
        return humanList
    }

    override fun getNegativeHumans(): List<Human> {
        val humanList = db.appDao().getNegativeHumans()
        return humanList
    }

    override fun insertHuman(human: Human) {
        db.appDao().insertHuman(human)
    }

    override fun getLastHumanId(): Int {
        return db.appDao().getLastHumanId()
    }

    override fun addSum(humanId: Int, sum: BigDecimal) {
        db.appDao().addSum(humanId = humanId, sum = sum)
    }

    override fun getAllDebtsSum(currency: String): List<BigDecimal> {
        return db.appDao().getAllDebtsSum(currency)
    }

    override fun getHumanSumDebtUseCase(humanId: Int): BigDecimal {
        return db.appDao().getHumanSumDebt(humanId = humanId)
    }

    override fun deleteHumanById(id: Int) {
        db.appDao().deleteHumanById(id = id)
    }

    override fun updateHuman(human: Human) {
        check(db.appDao().updateHumanDetails(human.id, human.name, human.photo) == 1)
    }

    override fun setCardMode(id: Int, mode: String) {
        check(db.appDao().updateCardMode(id, mode) == 1)
    }

    override fun getJournalEntries(humanId: Int) = db.appDao().getJournalEntries(humanId)

    override fun getJournalTotals(): Map<Int, BigDecimal> =
        db.appDao().getAllJournalEntries().groupingBy { it.humanId }
            .fold(BigDecimal.ZERO) { total, row -> total + row.amount }

    override fun saveJournalEntry(entry: JournalEntryData) = db.appDao().saveJournalEntry(entry)

    override fun deleteJournalEntry(humanId: Int, id: Int, requestId: String): Boolean =
        db.appDao().deleteJournalEntry(humanId, id, requestId) == 1
}
