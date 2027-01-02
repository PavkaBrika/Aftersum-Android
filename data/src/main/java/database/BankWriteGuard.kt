package database

import kotlinx.coroutines.sync.Mutex

/** Covers the gap between retaining a safety copy and replacing its source database. */
object BankWriteGuard {
    val mutex = Mutex()
}
