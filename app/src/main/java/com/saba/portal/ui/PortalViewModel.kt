package com.saba.portal.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.saba.portal.SabaPortalApp
import com.saba.portal.data.local.*
import com.saba.portal.domain.CardInspectionResult
import com.saba.portal.domain.InvoiceLine
import com.saba.portal.sync.PortalSyncWorker
import com.saba.portal.update.GitHubReleaseInfo
import com.saba.portal.update.GitHubUpdateManager
import com.saba.portal.update.UpdateCheckResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class PortalViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as SabaPortalApp
    private val repo = app.repository

    val savedAccounts: StateFlow<List<SavedAccountEntity>> =
        repo.observeSavedAccounts().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeAccount: StateFlow<SavedAccountEntity?> =
        repo.observeActiveAccount().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val routerProfiles: StateFlow<List<RouterProfileEntity>> =
        repo.observeRouterProfiles().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val activeKey: Flow<String> = activeAccount.map { it?.accountKey.orEmpty() }.distinctUntilChanged()

    val distributorSummary: StateFlow<DistributorSummaryEntity?> = activeKey
        .flatMapLatest { k -> if (k.isEmpty()) flowOf(null) else repo.observeDistributorSummary(k) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val custodies: StateFlow<List<CustodyBatchEntity>> = activeKey
        .flatMapLatest { k -> if (k.isEmpty()) flowOf(emptyList()) else repo.observeCustodies(k) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val custodyPlans: StateFlow<List<CustodyPlanEntity>> = activeKey
        .flatMapLatest { k -> if (k.isEmpty()) flowOf(emptyList()) else repo.observeCustodyPlans(k) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val vouchers: StateFlow<List<VoucherItemEntity>> = activeKey
        .flatMapLatest { k -> if (k.isEmpty()) flowOf(emptyList()) else repo.observeVouchers(k) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val shops: StateFlow<List<GroceryShopEntity>> = activeKey
        .flatMapLatest { k -> if (k.isEmpty()) flowOf(emptyList()) else repo.observeShops(k) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allPrices: StateFlow<List<GroceryPriceEntity>> = activeKey
        .flatMapLatest { k -> if (k.isEmpty()) flowOf(emptyList()) else repo.observeAllPrices(k) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val movements: StateFlow<List<LedgerMovementEntity>> = activeKey
        .flatMapLatest { k -> if (k.isEmpty()) flowOf(emptyList()) else repo.observeMovements(k) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val orders: StateFlow<List<GroceryOrderEntity>> = activeKey
        .flatMapLatest { k -> if (k.isEmpty()) flowOf(emptyList()) else repo.observeOrders(k) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val remittances: StateFlow<List<RemittanceEntity>> = activeKey
        .flatMapLatest { k -> if (k.isEmpty()) flowOf(emptyList()) else repo.observeRemittances(k) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val expenses: StateFlow<List<ExpenseEntity>> = activeKey
        .flatMapLatest { k -> if (k.isEmpty()) flowOf(emptyList()) else repo.observeExpenses(k) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val incentives: StateFlow<List<IncentiveEntity>> = activeKey
        .flatMapLatest { k -> if (k.isEmpty()) flowOf(emptyList()) else repo.observeIncentives(k) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val outbox: StateFlow<List<OutboxOpEntity>> = activeKey
        .flatMapLatest { k -> if (k.isEmpty()) flowOf(emptyList()) else repo.observeOutbox(k) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _inspectionResult = MutableStateFlow<CardInspectionResult?>(null)
    val inspectionResult: StateFlow<CardInspectionResult?> = _inspectionResult.asStateFlow()

    private val _amountsHidden = MutableStateFlow(false)
    val amountsHidden: StateFlow<Boolean> = _amountsHidden.asStateFlow()

    private val _availableUpdate = MutableStateFlow<GitHubReleaseInfo?>(null)
    val availableUpdate: StateFlow<GitHubReleaseInfo?> = _availableUpdate.asStateFlow()

    private val _updateProgress = MutableStateFlow<Int?>(null)
    val updateProgress: StateFlow<Int?> = _updateProgress.asStateFlow()

    init {
        if (GitHubUpdateManager.shouldRunAutoCheck(app)) {
            GitHubUpdateManager.markAutoCheckDone(app)
            checkForUpdates(manual = false)
        }
    }

    fun toggleAmountsHidden() {
        _amountsHidden.value = !_amountsHidden.value
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun clearInspectionResult() {
        _inspectionResult.value = null
    }

    fun loginDistributor(endpoint: String, accountCode: String, password: String) {
        launchTask {
            repo.loginDistributor(endpoint, accountCode, password)
            _statusMessage.value = "تم تسجيل الدخول لحساب الموزع"
        }
    }

    fun pairDistributor(bundleJson: String) {
        launchTask {
            repo.pairDistributor(bundleJson)
            _statusMessage.value = "تم ربط حساب الموزع بنجاح"
        }
    }

    fun claimGroceryInvite(endpoint: String, inviteCode: String, password: String) {
        launchTask {
            repo.claimGroceryInvite(endpoint, inviteCode, password)
            _statusMessage.value = "تم تفعيل حساب البقالة بنجاح"
        }
    }

    fun loginGrocery(endpoint: String, accountCode: String, password: String) {
        launchTask {
            repo.loginGrocery(endpoint, accountCode, password)
            _statusMessage.value = "تم تسجيل الدخول لحساب البقالة"
        }
    }

    fun activateSavedAccount(account: SavedAccountEntity) {
        launchTask {
            repo.activateSavedAccount(account)
            repo.syncActiveAccount()
        }
    }

    fun logout() {
        viewModelScope.launch {
            repo.logoutActive()
        }
    }

    fun removeSavedAccount(accountKey: String) {
        viewModelScope.launch {
            repo.removeSavedAccount(accountKey)
        }
    }

    fun syncNow() {
        launchTask {
            val msg = repo.syncActiveAccount().getOrThrow()
            _statusMessage.value = msg
        }
    }

    fun observeShop(shopId: String): Flow<GroceryShopEntity?> = activeKey
        .flatMapLatest { k -> if (k.isEmpty()) flowOf(null) else repo.observeShop(k, shopId) }

    fun observeShopMovements(shopId: String): Flow<List<LedgerMovementEntity>> = activeKey
        .flatMapLatest { k -> if (k.isEmpty()) flowOf(emptyList()) else repo.observeShopMovements(k, shopId) }

    fun createShop(name: String, phone: String, notes: String, notifyChannel: String = "none") {
        val acc = activeAccount.value ?: return
        launchTask {
            repo.createOrUpdateShop(acc.accountKey, name, phone, notes, acc.currency, notifyChannel)
            PortalSyncWorker.enqueueNow(app)
            _statusMessage.value = "تم حفظ البقالة وجاري المزامنة"
        }
    }

    fun updateShop(shop: GroceryShopEntity, name: String, phone: String, notes: String, notifyChannel: String) {
        val acc = activeAccount.value ?: return
        launchTask {
            repo.updateShop(acc.accountKey, shop, name, phone, notes, notifyChannel)
            PortalSyncWorker.enqueueNow(app)
            _statusMessage.value = "تم تحديث بيانات البقالة وإعدادات الإشعارات"
        }
    }

    fun saveCollectionReminder(shop: GroceryShopEntity, dueDate: String?, note: String) {
        val acc = activeAccount.value ?: return
        viewModelScope.launch {
            repo.updateCollectionReminder(acc.accountKey, shop, dueDate, note)
            _statusMessage.value = if (dueDate.isNullOrBlank()) "تم حذف موعد التحصيل" else "تم حفظ موعد التحصيل"
        }
    }

    fun recordDelivery(shop: GroceryShopEntity, lines: List<InvoiceLine>, note: String, onDone: (LedgerMovementEntity) -> Unit) {
        val acc = activeAccount.value ?: return
        launchTask {
            val m = repo.recordShopDelivery(acc.accountKey, shop, lines, note)
            PortalSyncWorker.enqueueNow(app)
            _statusMessage.value = "تم تسجيل فاتورة التسليم"
            onDone(m)
        }
    }

    fun recordShopMovement(
        shop: GroceryShopEntity,
        kind: String,
        amountMinor: Long,
        note: String,
        onSaved: (GroceryShopEntity, LedgerMovementEntity) -> Unit = { _, _ -> }
    ) {
        val acc = activeAccount.value ?: return
        launchTask {
            val movement = repo.recordShopMovement(acc.accountKey, shop, kind, amountMinor, note)
            val updatedShop = shop.copy(balanceMinor = movement.balanceAfterMinor)
            PortalSyncWorker.enqueueNow(app)
            _statusMessage.value = "تم حفظ الحركة المالية"
            onSaved(updatedShop, movement)
        }
    }

    fun deleteShopMovement(movement: LedgerMovementEntity) {
        val acc = activeAccount.value ?: return
        launchTask {
            repo.deleteShopMovement(acc.accountKey, movement)
            PortalSyncWorker.enqueueNow(app)
            _statusMessage.value = "تم حذف الحركة وإعادة احتساب الرصيد"
        }
    }

    fun decideOrder(order: GroceryOrderEntity, status: String, reason: String = "") {
        val acc = activeAccount.value ?: return
        launchTask {
            repo.decideGroceryOrder(acc.accountKey, order, status, reason)
            PortalSyncWorker.enqueueNow(app)
            _statusMessage.value = "تم تحديث حالة الطلب"
        }
    }

    fun requestRemittance(amountMinor: Long, provider: String, reference: String, note: String, custodyId: String? = null) {
        val acc = activeAccount.value ?: return
        launchTask {
            repo.requestRemittance(acc.accountKey, amountMinor, provider, reference, note, custodyId)
            PortalSyncWorker.enqueueNow(app)
            _statusMessage.value = "تم إرسال طلب اعتماد الحوالة"
        }
    }

    fun saveExpense(bucket: String, amountMinor: Long, note: String, date: String, existing: ExpenseEntity? = null) {
        val acc = activeAccount.value ?: return
        launchTask {
            repo.saveExpense(acc.accountKey, bucket, amountMinor, note, date, existing)
            if (bucket == "owner") PortalSyncWorker.enqueueNow(app)
            _statusMessage.value = "تم حفظ المصروف"
        }
    }

    fun submitPersonalExpense(expense: ExpenseEntity) {
        val acc = activeAccount.value ?: return
        launchTask {
            repo.submitPersonalExpenseToOwner(acc.accountKey, expense)
            PortalSyncWorker.enqueueNow(app)
            _statusMessage.value = "تم إرسال المصروف للمالك"
        }
    }

    fun deleteExpense(expense: ExpenseEntity) {
        viewModelScope.launch {
            repo.deleteLocalExpense(expense)
            _statusMessage.value = "تم حذف المصروف"
        }
    }

    fun dispenseUrgentVoucher(voucher: VoucherItemEntity, onDispensed: () -> Unit = {}) {
        val acc = activeAccount.value ?: return
        launchTask {
            repo.dispenseUrgentVoucher(acc.accountKey, voucher)
            PortalSyncWorker.enqueueNow(app)
            onDispensed()
        }
    }

    fun submitGroceryOrder(items: List<InvoiceLine>, note: String) {
        val acc = activeAccount.value ?: return
        launchTask {
            repo.submitGroceryOrder(acc.accountKey, acc.accountId, acc.displayName, items, note)
            PortalSyncWorker.enqueueNow(app)
            _statusMessage.value = "تم حفظ الطلب وجاري الإرسال للمورد"
        }
    }

    fun sellGroceryVoucher(voucher: VoucherItemEntity, onSold: () -> Unit = {}) {
        val acc = activeAccount.value ?: return
        launchTask {
            repo.sellGroceryVoucher(acc.accountKey, voucher)
            PortalSyncWorker.enqueueNow(app)
            onSold()
        }
    }

    fun saveRouterProfile(name: String, host: String, port: Int, username: String, password: String, useTls: Boolean, system: String) {
        launchTask {
            val res = repo.testRouterConnection(host, port, username, password, useTls)
            val (identity, version) = res.getOrThrow()
            repo.saveRouterProfile(name.ifBlank { identity }, host, port, username, password, useTls, system, true)
            _statusMessage.value = "تم ربط الراوتر بنجاح ($identity · RouterOS $version)"
        }
    }

    fun deleteRouterProfile(id: String) {
        viewModelScope.launch {
            repo.deleteRouterProfile(id)
            _statusMessage.value = "تم حذف ملف الراوتر"
        }
    }

    fun inspectCard(query: String) {
        launchTask {
            val res = repo.inspectCardHybrid(query).getOrThrow()
            _inspectionResult.value = res
        }
    }

    fun checkForUpdates(manual: Boolean = true) {
        viewModelScope.launch {
            if (manual) _busy.value = true
            try {
                when (val result = GitHubUpdateManager.checkForUpdate()) {
                    is UpdateCheckResult.UpdateAvailable -> _availableUpdate.value = result.release
                    is UpdateCheckResult.UpToDate -> if (manual) _statusMessage.value = "التطبيق محدث لآخر إصدار (${result.currentVersion})"
                    is UpdateCheckResult.Error -> if (manual) _statusMessage.value = result.message
                }
            } finally {
                if (manual) _busy.value = false
            }
        }
    }

    fun dismissUpdate() {
        if (_updateProgress.value == null) {
            _availableUpdate.value = null
        }
    }

    fun downloadAndInstallUpdate(onNeedPermission: () -> Unit) {
        val release = _availableUpdate.value ?: return
        val apkUrl = release.apkDownloadUrl ?: return
        if (!GitHubUpdateManager.canInstallPackages(app)) {
            onNeedPermission()
            return
        }
        viewModelScope.launch {
            _updateProgress.value = 0
            try {
                val apkFile = GitHubUpdateManager.downloadApk(app, apkUrl, release.apkSizeBytes) { pct ->
                    _updateProgress.value = pct
                }
                _updateProgress.value = null
                _availableUpdate.value = null
                GitHubUpdateManager.installApk(app, apkFile)
            } catch (e: Exception) {
                _updateProgress.value = null
                _statusMessage.value = "فشل تنزيل التحديث: ${e.message ?: "خطأ غير معروف"}"
            }
        }
    }

    private fun launchTask(block: suspend () -> Unit) {
        viewModelScope.launch {
            _busy.value = true
            try {
                block()
            } catch (e: Exception) {
                _statusMessage.value = e.message ?: "حدث خطأ غير متوقع"
            } finally {
                _busy.value = false
            }
        }
    }
}
