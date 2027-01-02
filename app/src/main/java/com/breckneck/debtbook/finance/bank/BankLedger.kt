package com.breckneck.debtbook.finance.bank

import android.content.Context
import database.AppDataBase
import repository.BankStore

internal fun BankLedger(context: Context) = BankStore(AppDataBase(context.applicationContext))
