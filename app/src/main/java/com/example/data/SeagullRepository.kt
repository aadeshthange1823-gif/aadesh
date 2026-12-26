package com.example.data

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.Locale
import java.util.UUID

class SeagullRepository(
    internal val dao: RecordDao,
    internal val currentUserIdProvider: () -> String? = { null }
) {
    constructor(context: Context) : this(
        dao = SeagullLocalDatabase.getInstance(context).recordDao(),
        currentUserIdProvider = { LocalSessionPrefs.getActiveStaffId(context) }
    )

    internal var activeUid: String? = null
    internal var activeEmail: String = ""

    internal fun setSession(staff: StaffMember?) {
        activeUid = staff?.authUid?.ifBlank { staff.id }
        activeEmail = staff?.googleEmail.orEmpty()
    }

    internal fun requireUserId(): String =
        activeUid ?: currentUserIdProvider()
            ?: throw IllegalStateException("Please sign in before continuing.")

    internal fun newId(): String = UUID.randomUUID().toString().replace("-", "").take(16)

    // --- COMPANY SETUP & LOCAL AUTH ---
    suspend fun isSetupCompleted(): Boolean {
        val doc = dao.getDocument(COL_COMPANY_CONFIG, "main") ?: return false
        return runCatching { LocalJsonCodec.decodeCompanyConfig(doc.id, doc.payloadJson).setupCompleted }
            .getOrDefault(false)
    }

    suspend fun getCompanyConfigOnce(): Result<CompanyConfig?> = try {
        val doc = dao.getDocument(COL_COMPANY_CONFIG, "main")
        val cfg = doc?.let { LocalJsonCodec.decodeCompanyConfig(it.id, it.payloadJson) }
        Result.success(cfg)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.GET, "$COL_COMPANY_CONFIG/main")
        Result.failure(e)
    }

    suspend fun authenticateLocalUser(usernameOrEmail: String, passwordOrPin: String): Result<StaffMember> = try {
        val key = usernameOrEmail.trim().lowercase(Locale.ROOT)
        require(key.isNotBlank()) { "Enter username." }
        require(passwordOrPin.isNotBlank()) { "Enter password / PIN." }

        val allStaff = dao.listCollection(COL_STAFF).map { LocalJsonCodec.decodeStaff(it.id, it.payloadJson) }
        val match = allStaff.firstOrNull {
            it.username.trim().lowercase(Locale.ROOT) == key ||
                (it.googleEmail.isNotBlank() && it.googleEmail.trim().lowercase(Locale.ROOT) == key)
        } ?: return Result.failure(IllegalArgumentException("No staff account found for '$key'."))

        if (!match.active) {
            return Result.failure(IllegalStateException("This account is deactivated. Contact Admin."))
        }
        if (match.passwordHash.isBlank()) {
            return Result.failure(IllegalStateException("No password/PIN is set for this account. Contact Admin."))
        }
        if (!SecurityUtils.verifySecret(passwordOrPin, match.passwordSalt, match.passwordHash)) {
            return Result.failure(IllegalArgumentException("Incorrect password / PIN. Please try again."))
        }
        val uid = match.authUid.ifBlank { match.id }
        val normalized = match.copy(authUid = uid)
        setSession(normalized)
        Result.success(normalized)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun getStaffById(staffId: String): Result<StaffMember?> = try {
        val doc = dao.getDocument(COL_STAFF, staffId)
        val staff = doc?.let {
            val decoded = LocalJsonCodec.decodeStaff(it.id, it.payloadJson)
            decoded.copy(authUid = decoded.authUid.ifBlank { decoded.id })
        }
        Result.success(staff)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun resolveAndClaimCurrentStaff(): Result<StaffMember?> = try {
        val uid = requireUserId()
        val staff = dao.listCollection(COL_STAFF)
            .map { LocalJsonCodec.decodeStaff(it.id, it.payloadJson) }
            .firstOrNull { it.authUid == uid || it.id == uid }
            ?.let { it.copy(authUid = it.authUid.ifBlank { it.id }) }
        Result.success(staff)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    data class SetupStaffInput(
        val fullName: String,
        val username: String,
        val googleEmail: String,
        val mobile: String,
        val designation: String,
        val role: StaffRole,
        val fieldMarketing: Boolean,
        val pinOrPassword: String,
        val canGenerateAgreement: Boolean,
        val canEditOwnVisit: Boolean,
        val canViewAllCustomers: Boolean
    )

    suspend fun completeFirstTimeSetup(
        companyName: String,
        publicName: String,
        contactPhone: String,
        preferredLanguage: String,
        accounts: List<SetupStaffInput>
    ): Result<StaffMember> = try {
        val nowMillis = System.currentTimeMillis()
        val nowTs = AppTimestamp(nowMillis / 1000L, 0)
        val ownerInput = accounts.firstOrNull { it.role == StaffRole.ADMIN_1 }
            ?: error("Admin 1 (Owner) account is required.")
        require(ownerInput.fullName.isNotBlank() && ownerInput.username.isNotBlank()) {
            "Admin 1 full name and username are required."
        }
        require(ownerInput.pinOrPassword.length >= 4) {
            "Set an Admin 1 password / PIN (at least 4 characters)."
        }

        val ownerId = "admin_owner_1"
        val ownerSalt = SecurityUtils.generateSalt()
        val ownerHash = SecurityUtils.hashSecret(ownerInput.pinOrPassword, ownerSalt)
        val owner = StaffMember(
            id = ownerId,
            username = ownerInput.username.trim().lowercase(Locale.ROOT),
            fullName = ownerInput.fullName.trim(),
            role = StaffRole.ADMIN_1.name,
            googleEmail = ownerInput.googleEmail.trim().lowercase(Locale.ROOT),
            authUid = ownerId,
            mobile = ownerInput.mobile.trim(),
            designation = ownerInput.designation.trim().ifBlank { "Owner / Admin" },
            fieldMarketing = ownerInput.fieldMarketing,
            active = true,
            canGenerateAgreement = true,
            canEditOwnVisit = true,
            canViewAllCustomers = true,
            passwordHash = ownerHash,
            passwordSalt = ownerSalt,
            createdByUid = ownerId,
            createdAt = nowTs,
            updatedAt = nowTs
        )
        dao.upsert(RecordEntity(COL_STAFF, owner.id, LocalJsonCodec.encodeStaff(owner), nowMillis, nowMillis))

        val cfg = CompanyConfig(
            id = "main",
            companyName = companyName.trim().ifBlank { "SEAGULL ENTERPRISES PRIVATE FINANCE" },
            publicName = publicName.trim().ifBlank { "SANTOSH . S. HARCHANDE" },
            contactPhone = contactPhone.trim().ifBlank { "9867365562" },
            ownerUid = ownerId,
            ownerEmail = owner.googleEmail,
            setupCompleted = true,
            preferredLanguage = preferredLanguage,
            createdAt = nowTs,
            updatedAt = nowTs
        )
        dao.upsert(RecordEntity(COL_COMPANY_CONFIG, "main", LocalJsonCodec.encodeCompanyConfig(cfg), nowMillis, nowMillis))

        accounts.filter { it.role != StaffRole.ADMIN_1 }.forEachIndexed { idx, input ->
            if (input.fullName.isBlank() || input.username.isBlank()) return@forEachIndexed
            val salt = if (input.pinOrPassword.isNotBlank()) SecurityUtils.generateSalt() else ""
            val hash = if (input.pinOrPassword.isNotBlank()) SecurityUtils.hashSecret(input.pinOrPassword, salt) else ""
            val docId = if (input.role == StaffRole.ADMIN_2) "admin_sir_2" else "emp_${idx + 1}"
            val member = StaffMember(
                id = docId,
                username = input.username.trim().lowercase(Locale.ROOT),
                fullName = input.fullName.trim(),
                role = input.role.name,
                googleEmail = input.googleEmail.trim().lowercase(Locale.ROOT),
                authUid = docId,
                mobile = input.mobile.trim(),
                designation = input.designation.trim().ifBlank {
                    if (input.fieldMarketing) "Field Marketing Executive" else "Office Executive"
                },
                fieldMarketing = input.fieldMarketing,
                active = true,
                canGenerateAgreement = input.canGenerateAgreement,
                canEditOwnVisit = input.canEditOwnVisit,
                canViewAllCustomers = input.canViewAllCustomers,
                passwordHash = hash,
                passwordSalt = salt,
                createdByUid = ownerId,
                createdAt = nowTs,
                updatedAt = nowTs
            )
            dao.upsert(RecordEntity(COL_STAFF, member.id, LocalJsonCodec.encodeStaff(member), nowMillis, nowMillis))
        }

        val initialDraft = AgreementDraft(
            id = "master",
            title = "Master Security Agreement Draft",
            bodyText = "Paste or type your authorized agreement draft here. Available placeholders: {CUSTOMER_NAME}, {MOBILE}, {AGREEMENT_DATE}, {VEHICLE_NUMBER}",
            updatedByUid = ownerId,
            updatedByName = owner.fullName,
            createdAt = nowTs,
            updatedAt = nowTs
        )
        dao.upsert(RecordEntity(COL_DRAFTS, "master", LocalJsonCodec.encodeDraft(initialDraft), nowMillis, nowMillis))

        setSession(owner)
        recordAuditLog(
            action = "COMPANY_SETUP",
            entityType = "CompanyConfig",
            entityId = "main",
            summary = "Completed offline company setup on this device.",
            actorUid = ownerId,
            actorName = owner.fullName,
            actorRole = owner.role
        )
        Result.success(owner)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, "$COL_COMPANY_CONFIG/main")
        Result.failure(e)
    }

    // --- STAFF MANAGEMENT ---
    fun observeStaff(isAdmin: Boolean): Flow<List<StaffMember>> =
        dao.observeCollection(COL_STAFF).map { rows ->
            val uid = activeUid ?: currentUserIdProvider().orEmpty()
            rows.map { LocalJsonCodec.decodeStaff(it.id, it.payloadJson) }
                .filter { isAdmin || it.authUid == uid || it.id == uid }
                .sortedWith(compareBy({ !it.staffRole.isAdmin }, { it.fullName.lowercase(Locale.ROOT) }))
        }

    suspend fun saveStaffMember(
        existingId: String?,
        input: SetupStaffInput,
        active: Boolean,
        actor: StaffMember
    ): Result<Unit> = try {
        val uid = requireUserId()
        val nowMillis = System.currentTimeMillis()
        val nowTs = AppTimestamp(nowMillis / 1000L, 0)
        val docId = if (existingId.isNullOrBlank()) newId() else existingId
        val existingDoc = if (!existingId.isNullOrBlank()) dao.getDocument(COL_STAFF, existingId) else null
        val existing = existingDoc?.let { LocalJsonCodec.decodeStaff(it.id, it.payloadJson) }

        val salt = if (input.pinOrPassword.isNotBlank()) SecurityUtils.generateSalt() else existing?.passwordSalt.orEmpty()
        val hash = if (input.pinOrPassword.isNotBlank()) SecurityUtils.hashSecret(input.pinOrPassword, salt) else existing?.passwordHash.orEmpty()

        val saved = StaffMember(
            id = docId,
            username = input.username.trim().lowercase(Locale.ROOT),
            fullName = input.fullName.trim(),
            role = input.role.name,
            googleEmail = input.googleEmail.trim().lowercase(Locale.ROOT),
            authUid = existing?.authUid?.ifBlank { docId } ?: docId,
            mobile = input.mobile.trim(),
            designation = input.designation.trim(),
            fieldMarketing = input.fieldMarketing,
            active = active,
            canGenerateAgreement = input.canGenerateAgreement,
            canEditOwnVisit = input.canEditOwnVisit,
            canViewAllCustomers = input.canViewAllCustomers,
            passwordHash = hash,
            passwordSalt = salt,
            createdByUid = existing?.createdByUid ?: uid,
            createdAt = existing?.createdAt ?: nowTs,
            updatedAt = nowTs
        )
        dao.upsert(RecordEntity(COL_STAFF, docId, LocalJsonCodec.encodeStaff(saved), existingDoc?.createdMillis ?: nowMillis, nowMillis))

        recordAuditLog(
            action = if (existingId.isNullOrBlank()) "STAFF_CREATE" else "STAFF_EDIT",
            entityType = "StaffMember",
            entityId = docId,
            summary = "${if (existingId.isNullOrBlank()) "Added" else "Updated"} ${input.fullName} (${input.role.label}, active=$active)",
            actorUid = uid,
            actorName = actor.fullName,
            actorRole = actor.role
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, COL_STAFF)
        Result.failure(e)
    }

    suspend fun changeOwnPin(staffId: String, newPin: String): Result<Unit> = try {
        requireUserId()
        require(newPin.length >= 4) { "Passcode/PIN must be at least 4 characters." }
        val doc = dao.getDocument(COL_STAFF, staffId)
            ?: return Result.failure(IllegalStateException("Staff record not found."))
        val current = LocalJsonCodec.decodeStaff(doc.id, doc.payloadJson)
        val salt = SecurityUtils.generateSalt()
        val hash = SecurityUtils.hashSecret(newPin, salt)
        val nowMillis = System.currentTimeMillis()
        val updated = current.copy(passwordHash = hash, passwordSalt = salt, updatedAt = AppTimestamp(nowMillis / 1000L, 0))
        dao.upsert(RecordEntity(COL_STAFF, staffId, LocalJsonCodec.encodeStaff(updated), doc.createdMillis, nowMillis))
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "$COL_STAFF/$staffId")
        Result.failure(e)
    }

    // --- CUSTOMERS ---
    fun observeCustomers(isAdmin: Boolean, canViewAll: Boolean): Flow<List<Customer>> =
        dao.observeCollection(COL_CUSTOMERS).map { rows ->
            val uid = activeUid ?: currentUserIdProvider().orEmpty()
            rows.map { LocalJsonCodec.decodeCustomer(it.id, it.payloadJson) }
                .filter { isAdmin || canViewAll || it.createdByUid == uid }
                .sortedByDescending { it.createdAt?.seconds ?: 0L }
        }

    suspend fun saveCustomer(
        existingId: String?,
        fullName: String,
        mobile: String,
        address: String,
        vehicleNumber: String,
        vehicleDetails: String,
        category: FinanceCategory,
        notes: String,
        actor: StaffMember
    ): Result<String> = try {
        val uid = requireUserId()
        require(fullName.trim().length >= 2) { "Enter valid customer name." }
        require(SecurityUtils.isValidMobile(mobile)) { "Enter valid mobile number." }
        require(address.trim().length >= 2) { "Enter customer address." }

        val nowMillis = System.currentTimeMillis()
        val nowTs = AppTimestamp(nowMillis / 1000L, 0)
        val isCreate = existingId.isNullOrBlank()
        val docId = if (isCreate) newId() else existingId!!
        val existingDoc = if (!isCreate) dao.getDocument(COL_CUSTOMERS, docId) else null
        val existing = existingDoc?.let { LocalJsonCodec.decodeCustomer(it.id, it.payloadJson) }

        val record = Customer(
            id = docId,
            fullName = fullName.trim(),
            mobile = mobile.trim(),
            address = address.trim(),
            vehicleNumber = vehicleNumber.trim().uppercase(Locale.ROOT),
            vehicleDetails = vehicleDetails.trim(),
            financeCategory = category.name,
            notes = notes.trim(),
            assignedEmployeeUid = existing?.assignedEmployeeUid.orEmpty(),
            createdByUid = existing?.createdByUid ?: uid,
            createdByName = existing?.createdByName ?: actor.fullName,
            createdAt = existing?.createdAt ?: nowTs,
            updatedAt = nowTs
        )
        dao.upsert(RecordEntity(COL_CUSTOMERS, docId, LocalJsonCodec.encodeCustomer(record), existingDoc?.createdMillis ?: nowMillis, nowMillis))

        if (isCreate) {
            createNotification(
                targetRole = "ADMIN",
                targetUid = "",
                type = "NEW_CUSTOMER",
                title = "New Customer Added",
                message = "${fullName.trim()} (${category.label}) added by ${actor.fullName}",
                actorName = actor.fullName
            )
        }
        recordAuditLog(
            action = if (isCreate) "CUSTOMER_CREATE" else "CUSTOMER_EDIT",
            entityType = "Customer",
            entityId = docId,
            summary = "${if (isCreate) "Created" else "Edited"} customer ${fullName.trim()} (${mobile.trim()})",
            actorUid = uid,
            actorName = actor.fullName,
            actorRole = actor.role
        )
        Result.success(docId)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, COL_CUSTOMERS)
        Result.failure(e)
    }

    suspend fun deleteCustomer(customer: Customer, actor: StaffMember): Result<Unit> = try {
        val uid = requireUserId()
        dao.delete(COL_CUSTOMERS, customer.id)
        recordAuditLog(
            action = "CUSTOMER_DELETE",
            entityType = "Customer",
            entityId = customer.id,
            summary = "Deleted customer ${customer.fullName} (${customer.mobile})",
            actorUid = uid,
            actorName = actor.fullName,
            actorRole = actor.role
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.DELETE, "$COL_CUSTOMERS/${customer.id}")
        Result.failure(e)
    }

    // --- ENQUIRIES ---
    fun observeEnquiries(isAdmin: Boolean): Flow<List<Enquiry>> =
        dao.observeCollection(COL_ENQUIRIES).map { rows ->
            val uid = activeUid ?: currentUserIdProvider().orEmpty()
            rows.map { LocalJsonCodec.decodeEnquiry(it.id, it.payloadJson) }
                .filter { isAdmin || it.createdByUid == uid || it.assignedEmployeeUid == uid }
                .sortedByDescending { it.createdAt?.seconds ?: 0L }
        }

    suspend fun saveEnquiry(
        existingId: String?,
        customerName: String,
        mobile: String,
        serviceRequired: FinanceCategory,
        enquiryDate: String,
        followUpDate: String,
        notes: String,
        assignedEmployeeUid: String,
        assignedEmployeeName: String,
        status: EnquiryStatus,
        actor: StaffMember
    ): Result<Unit> = try {
        val uid = requireUserId()
        require(customerName.trim().length >= 2) { "Customer name is required." }
        require(SecurityUtils.isValidMobile(mobile)) { "Valid mobile number is required." }

        val nowMillis = System.currentTimeMillis()
        val nowTs = AppTimestamp(nowMillis / 1000L, 0)
        val isCreate = existingId.isNullOrBlank()
        val docId = if (isCreate) newId() else existingId!!
        val existingDoc = if (!isCreate) dao.getDocument(COL_ENQUIRIES, docId) else null
        val existing = existingDoc?.let { LocalJsonCodec.decodeEnquiry(it.id, it.payloadJson) }

        val saved = if (isCreate || actor.staffRole.isAdmin) {
            Enquiry(
                id = docId,
                customerName = customerName.trim(),
                mobile = mobile.trim(),
                serviceRequired = serviceRequired.name,
                enquiryDate = if (isCreate) enquiryDate.ifBlank { DateFormatUtils.todayKey() } else (existing?.enquiryDate ?: enquiryDate),
                followUpDate = followUpDate.trim(),
                notes = notes.trim(),
                assignedEmployeeUid = assignedEmployeeUid.trim(),
                assignedEmployeeName = assignedEmployeeName.trim(),
                status = status.name,
                createdByUid = existing?.createdByUid ?: uid,
                createdByName = existing?.createdByName ?: actor.fullName,
                createdAt = existing?.createdAt ?: nowTs,
                updatedAt = nowTs
            )
        } else {
            (existing ?: Enquiry(id = docId)).copy(
                status = status.name,
                followUpDate = followUpDate.trim(),
                notes = notes.trim(),
                updatedAt = nowTs
            )
        }
        dao.upsert(RecordEntity(COL_ENQUIRIES, docId, LocalJsonCodec.encodeEnquiry(saved), existingDoc?.createdMillis ?: nowMillis, nowMillis))

        if (isCreate) {
            createNotification(
                targetRole = "ADMIN",
                targetUid = "",
                type = "NEW_ENQUIRY",
                title = "New Enquiry Submitted",
                message = "${customerName.trim()} for ${serviceRequired.label}",
                actorName = actor.fullName
            )
            if (assignedEmployeeUid.isNotBlank() && assignedEmployeeUid != uid) {
                createNotification(
                    targetRole = "EMPLOYEE",
                    targetUid = assignedEmployeeUid,
                    type = "FOLLOW_UP_DUE",
                    title = "New Enquiry Assigned",
                    message = "Follow up with ${customerName.trim()} (${mobile.trim()})",
                    actorName = actor.fullName
                )
            }
        }
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, COL_ENQUIRIES)
        Result.failure(e)
    }

    // --- AGREEMENT DRAFT & GENERATED AGREEMENTS ---
    fun observeMasterDraft(): Flow<AgreementDraft?> =
        dao.observeDocument(COL_DRAFTS, "master").map { doc ->
            doc?.let { LocalJsonCodec.decodeDraft(it.id, it.payloadJson) }
        }

    suspend fun saveMasterDraft(title: String, bodyText: String, actor: StaffMember): Result<Unit> = try {
        val uid = requireUserId()
        require(bodyText.isNotBlank()) { "Agreement draft text cannot be empty." }
        val nowMillis = System.currentTimeMillis()
        val nowTs = AppTimestamp(nowMillis / 1000L, 0)
        val existingDoc = dao.getDocument(COL_DRAFTS, "master")
        val existing = existingDoc?.let { LocalJsonCodec.decodeDraft(it.id, it.payloadJson) }
        val saved = AgreementDraft(
            id = "master",
            title = title.trim().ifBlank { "Master Security Agreement Draft" },
            bodyText = bodyText,
            updatedByUid = uid,
            updatedByName = actor.fullName,
            createdAt = existing?.createdAt ?: nowTs,
            updatedAt = nowTs
        )
        dao.upsert(RecordEntity(COL_DRAFTS, "master", LocalJsonCodec.encodeDraft(saved), existingDoc?.createdMillis ?: nowMillis, nowMillis))
        recordAuditLog(
            action = "DRAFT_EDIT",
            entityType = "AgreementDraft",
            entityId = "master",
            summary = "Updated master agreement draft (${bodyText.length} chars)",
            actorUid = uid,
            actorName = actor.fullName,
            actorRole = actor.role
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, "$COL_DRAFTS/master")
        Result.failure(e)
    }

    fun observeAgreements(isAdmin: Boolean): Flow<List<AgreementRecord>> =
        dao.observeCollection(COL_AGREEMENTS).map { rows ->
            val uid = activeUid ?: currentUserIdProvider().orEmpty()
            rows.map { LocalJsonCodec.decodeAgreement(it.id, it.payloadJson) }
                .filter { isAdmin || it.createdByUid == uid }
                .sortedByDescending { it.createdAt?.seconds ?: 0L }
        }

    suspend fun createAgreementRecord(
        customer: Customer,
        agreementDate: String,
        vehicleNumber: String,
        renderedContent: String,
        actor: StaffMember
    ): Result<AgreementRecord> = try {
        val uid = requireUserId()
        val nowMillis = System.currentTimeMillis()
        val nowTs = AppTimestamp(nowMillis / 1000L, 0)
        val docId = newId()
        val agNo = "SG-${DateFormatUtils.todayKey().replace("-", "")}-${docId.take(4).uppercase(Locale.ROOT)}"
        val record = AgreementRecord(
            id = docId,
            agreementNumber = agNo,
            customerId = customer.id,
            customerName = customer.fullName,
            mobile = customer.mobile,
            vehicleNumber = vehicleNumber.trim().uppercase(Locale.ROOT),
            financeCategory = customer.financeCategory,
            agreementDate = agreementDate.ifBlank { DateFormatUtils.todayKey() },
            renderedContent = renderedContent,
            createdByUid = uid,
            createdByName = actor.fullName,
            createdAt = nowTs,
            updatedAt = nowTs
        )
        dao.upsert(RecordEntity(COL_AGREEMENTS, docId, LocalJsonCodec.encodeAgreement(record), nowMillis, nowMillis))
        createNotification(
            targetRole = "ADMIN",
            targetUid = "",
            type = "AGREEMENT_CREATED",
            title = "Agreement Generated",
            message = "$agNo created for ${customer.fullName} by ${actor.fullName}",
            actorName = actor.fullName
        )
        recordAuditLog(
            action = "AGREEMENT_CREATE",
            entityType = "AgreementRecord",
            entityId = docId,
            summary = "Generated agreement $agNo for ${customer.fullName}",
            actorUid = uid,
            actorName = actor.fullName,
            actorRole = actor.role
        )
        Result.success(record)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, COL_AGREEMENTS)
        Result.failure(e)
    }

    internal suspend fun createNotification(
        targetRole: String,
        targetUid: String,
        type: String,
        title: String,
        message: String,
        actorName: String
    ) {
        try {
            val nowMillis = System.currentTimeMillis()
            val nowTs = AppTimestamp(nowMillis / 1000L, 0)
            val id = newId()
            val notif = AppNotification(
                id = id,
                targetRole = targetRole,
                targetUid = targetUid,
                type = type,
                title = title.take(120),
                message = message.take(400),
                actorName = actorName.take(120),
                dateLabel = DateFormatUtils.todayKey(),
                timeLabel = DateFormatUtils.formatTimeLabel(),
                readByUids = emptyList(),
                createdAt = nowTs,
                updatedAt = nowTs
            )
            dao.upsert(RecordEntity(COL_NOTIFICATIONS, id, LocalJsonCodec.encodeNotification(notif), nowMillis, nowMillis))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, COL_NOTIFICATIONS)
        }
    }

    internal suspend fun recordAuditLog(
        action: String,
        entityType: String,
        entityId: String,
        summary: String,
        actorUid: String,
        actorName: String,
        actorRole: String
    ) {
        try {
            val nowMillis = System.currentTimeMillis()
            val id = newId()
            val log = AuditLog(
                id = id,
                action = action.take(60),
                entityType = entityType.take(60),
                entityId = entityId.take(128),
                summary = summary.take(500),
                actorUid = actorUid,
                actorName = actorName.take(120),
                actorRole = actorRole.take(40),
                createdAt = AppTimestamp(nowMillis / 1000L, 0)
            )
            dao.upsert(RecordEntity(COL_AUDIT_LOGS, id, LocalJsonCodec.encodeAuditLog(log), nowMillis, nowMillis))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, COL_AUDIT_LOGS)
        }
    }

    companion object {
        const val COL_COMPANY_CONFIG = "company_config"
        const val COL_STAFF = "staff"
        const val COL_CUSTOMERS = "customers"
        const val COL_ENQUIRIES = "enquiries"
        const val COL_DRAFTS = "agreement_drafts"
        const val COL_AGREEMENTS = "agreements"
        const val COL_ATTENDANCE = "attendance"
        const val COL_VISITS = "marketing_visits"
        const val COL_PAYMENTS = "payments"
        const val COL_NOTIFICATIONS = "notifications"
        const val COL_AUDIT_LOGS = "audit_logs"
        const val COL_BACKUPS = "backups"
    }
}
