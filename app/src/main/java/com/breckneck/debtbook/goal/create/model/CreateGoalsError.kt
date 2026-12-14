package com.breckneck.debtbook.goal.create.model

enum class NameError { EMPTY }

enum class SumError { ZERO, INVALID, NEGATIVE, BELOW_SAVINGS, TARGET_PRECISION, SAVINGS_PRECISION }

enum class SavedSumError { GREATER_THAN_SUM, INVALID, NEGATIVE }
