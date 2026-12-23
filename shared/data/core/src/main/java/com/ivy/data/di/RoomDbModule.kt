package com.ivy.data.di

import android.content.Context
import com.ivy.data.backup.BackupTransactionRunner
import com.ivy.data.backup.RoomBackupTransactionRunner
import com.ivy.data.db.IvyRoomDatabase
import com.ivy.data.db.dao.read.AccountDao
import com.ivy.data.db.dao.read.BudgetDao
import com.ivy.data.db.dao.read.CategoryDao
import com.ivy.data.db.dao.read.DailyStatementRunDao
import com.ivy.data.db.dao.read.ExchangeRatesDao
import com.ivy.data.db.dao.read.LoanDao
import com.ivy.data.db.dao.read.LoanRecordDao
import com.ivy.data.db.dao.read.PlannedPaymentRuleDao
import com.ivy.data.db.dao.read.SettingsDao
import com.ivy.data.db.dao.read.TagAssociationDao
import com.ivy.data.db.dao.read.TagDao
import com.ivy.data.db.dao.read.TransactionDao
import com.ivy.data.db.dao.read.UserDao
import com.ivy.data.db.dao.write.WriteAccountDao
import com.ivy.data.db.dao.write.WriteBudgetDao
import com.ivy.data.db.dao.write.WriteCategoryDao
import com.ivy.data.db.dao.write.WriteDailyStatementRunDao
import com.ivy.data.db.dao.write.WriteExchangeRatesDao
import com.ivy.data.db.dao.write.WriteLoanDao
import com.ivy.data.db.dao.write.WriteLoanRecordDao
import com.ivy.data.db.dao.write.WritePlannedPaymentRuleDao
import com.ivy.data.db.dao.write.WriteSettingsDao
import com.ivy.data.db.dao.write.WriteTagAssociationDao
import com.ivy.data.db.dao.write.WriteTagDao
import com.ivy.data.db.dao.write.WriteTransactionDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object RoomDbModule {

    @Provides
    fun provideBackupTransactionRunner(
        runner: RoomBackupTransactionRunner,
    ): BackupTransactionRunner = runner

    @Provides
    @Singleton
    fun provideIvyRoomDatabase(
        @ApplicationContext appContext: Context,
    ): IvyRoomDatabase = IvyRoomDatabase.create(applicationContext = appContext)

    @Provides
    fun provideUserDao(db: IvyRoomDatabase): UserDao = db.userDao

    @Provides
    fun provideAccountDao(db: IvyRoomDatabase): AccountDao = db.accountDao

    @Provides
    fun provideTransactionDao(db: IvyRoomDatabase): TransactionDao = db.transactionDao

    @Provides
    fun provideCategoryDao(db: IvyRoomDatabase): CategoryDao = db.categoryDao

    @Provides
    fun provideBudgetDao(db: IvyRoomDatabase): BudgetDao = db.budgetDao

    @Provides
    fun provideSettingsDao(db: IvyRoomDatabase): SettingsDao = db.settingsDao

    @Provides
    fun provideExchangeRatesDao(db: IvyRoomDatabase): ExchangeRatesDao = db.exchangeRatesDao

    @Provides
    fun provideLoanDao(db: IvyRoomDatabase): LoanDao = db.loanDao

    @Provides
    fun provideLoanRecordDao(db: IvyRoomDatabase): LoanRecordDao = db.loanRecordDao

    @Provides
    fun providePlannedPaymentRuleDao(db: IvyRoomDatabase): PlannedPaymentRuleDao =
        db.plannedPaymentRuleDao

    @Provides
    fun provideTagDao(db: IvyRoomDatabase): TagDao = db.tagDao

    @Provides
    fun provideTagAssociationDao(db: IvyRoomDatabase): TagAssociationDao = db.tagAssociationDao

    @Provides
    fun provideDailyStatementRunDao(db: IvyRoomDatabase): DailyStatementRunDao =
        db.dailyStatementRunDao

    @Provides
    fun provideWriteAccountDao(db: IvyRoomDatabase): WriteAccountDao = db.writeAccountDao

    @Provides
    fun provideWriteTransactionDao(db: IvyRoomDatabase): WriteTransactionDao =
        db.writeTransactionDao

    @Provides
    fun provideWriteCategoryDao(db: IvyRoomDatabase): WriteCategoryDao = db.writeCategoryDao

    @Provides
    fun provideWriteBudgetDao(db: IvyRoomDatabase): WriteBudgetDao = db.writeBudgetDao

    @Provides
    fun provideWriteSettingsDao(db: IvyRoomDatabase): WriteSettingsDao = db.writeSettingsDao

    @Provides
    fun provideWriteLoanDao(db: IvyRoomDatabase): WriteLoanDao = db.writeLoanDao

    @Provides
    fun provideWriteLoanRecordDao(db: IvyRoomDatabase): WriteLoanRecordDao =
        db.writeLoanRecordDao

    @Provides
    fun provideWritePlannedPaymentRuleDao(db: IvyRoomDatabase): WritePlannedPaymentRuleDao =
        db.writePlannedPaymentRuleDao

    @Provides
    fun provideWriteExchangeRatesDao(db: IvyRoomDatabase): WriteExchangeRatesDao =
        db.writeExchangeRatesDao

    @Provides
    fun provideWriteTagDao(db: IvyRoomDatabase): WriteTagDao = db.writeTagDao

    @Provides
    fun provideWriteTagAssociationDao(db: IvyRoomDatabase): WriteTagAssociationDao =
        db.writeTagAssociationDao

    @Provides
    fun provideWriteDailyStatementRunDao(db: IvyRoomDatabase): WriteDailyStatementRunDao =
        db.writeDailyStatementRunDao
}
