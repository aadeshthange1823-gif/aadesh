package com.example.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.Locale

class SeagullOperationsRepository(
    private val core: SeagullRepository
) {
    private val dao = core.dao

    // --- ATTENDANCE ---
    fun observeAttendance(isAdmin: Boolean): Flow<List<AttendanceRecord>> =
        dao.observeCollection(SeagullRepository.COL_ATTENDANCE).map { rows ->
            val uid = core.activeUid ?: core.currentUserIdProvider().orEmpty()
            rows.map { LocalJsonCodec.decodeAttendance(it.id, it.payloadJson) }
                .filter { isAdmin || it.employeeUid == uid }
                .sortedWith(compareByDescending<AttendanceRecord> { it.dateKey }.thenByDescending { it.inTimeMillis })
        }

    suspend fun markAttendanceIn(actor: StaffMember): Result<Unit> = try {
        val uid = core.requireUserId()
        val dateKey = DateFormatUtils.todayKey()
        val docId = "${uid}_${dateKey}"
        if (dao.getDocument(SeagullRepository.COL_ATTENDANCE, docId) != null) {
            return Result.failure(IllegalStateException("You have already marked IN for today ($dateKey)."))
        }
        val now = System.currentTimeMillis()
        val nowTs = AppTimestamp(now / 1000L, 0)
        val isLate = DateFormatUtils.isLateArrival(now)
        val timeLabel = DateFormatUtils.formatTimeLabel(now)
        val record = AttendanceRecord(
            id = docId,
            employeeUid = uid,
            employeeStaffId = actor.id,
            employeeName = actor.fullName,
            employeeRole = actor.role,
            dateKey = dateKey,
            inTimeMillis = now,
            outTimeMillis = 0L,
            inTimeLabel = timeLabel,
            outTimeLabel = "",
            status = if (isLate) "LATE" else "IN",
            lateArrival = isLate,
            workingDurationMinutes = 0L,
            createdAt = nowTs,
            updatedAt = nowTs
        )
        dao.upsert(RecordEntity(SeagullRepository.COL_ATTENDANCE, docId, LocalJsonCodec.encodeAttendance(record), now, now))
        core.createNotification(
            targetRole = "ADMIN",
            targetUid = "",
            type = "ATTENDANCE_IN",
            title = "Employee IN",
            message = "${actor.fullName} marked IN at $timeLabel${if (isLate) " (Late)" else ""}",
            actorName = actor.fullName
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, SeagullRepository.COL_ATTENDANCE)
        Result.failure(e)
    }

    suspend fun markAttendanceOut(todayRecord: AttendanceRecord, actor: StaffMember): Result<Unit> = try {
        core.requireUserId()
        if (todayRecord.inTimeMillis <= 0L) {
            return Result.failure(IllegalStateException("Please mark IN first before marking OUT."))
        }
        if (todayRecord.outTimeMillis > 0L) {
            return Result.failure(IllegalStateException("You have already marked OUT for today."))
        }
        val now = System.currentTimeMillis().coerceAtLeast(todayRecord.inTimeMillis + 1000L)
        val durationMin = ((now - todayRecord.inTimeMillis) / 60_000L).coerceIn(0L, 1440L)
        val timeLabel = DateFormatUtils.formatTimeLabel(now)
        val existingDoc = dao.getDocument(SeagullRepository.COL_ATTENDANCE, todayRecord.id)
        val updated = todayRecord.copy(
            outTimeMillis = now,
            outTimeLabel = timeLabel,
            status = "OUT",
            workingDurationMinutes = durationMin,
            updatedAt = AppTimestamp(now / 1000L, 0)
        )
        dao.upsert(
            RecordEntity(
                SeagullRepository.COL_ATTENDANCE,
                todayRecord.id,
                LocalJsonCodec.encodeAttendance(updated),
                existingDoc?.createdMillis ?: todayRecord.inTimeMillis,
                now
            )
        )
        core.createNotification(
            targetRole = "ADMIN",
            targetUid = "",
            type = "ATTENDANCE_OUT",
            title = "Employee OUT",
            message = "${actor.fullName} marked OUT at $timeLabel (${DateFormatUtils.formatDuration(durationMin)})",
            actorName = actor.fullName
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "${SeagullRepository.COL_ATTENDANCE}/${todayRecord.id}")
        Result.failure(e)
    }

    suspend fun correctAttendanceByAdmin(
        record: AttendanceRecord,
        newStatus: String,
        newInLabel: String,
        newOutLabel: String,
        newDurationMinutes: Long,
        reason: String,
        actor: StaffMember
    ): Result<Unit> = try {
        val uid = core.requireUserId()
        require(reason.trim().length >= 3) { "A correction reason is required for audit logging." }
        val now = System.currentTimeMillis()
        val existingDoc = dao.getDocument(SeagullRepository.COL_ATTENDANCE, record.id)
        val updated = record.copy(
            status = newStatus,
            inTimeLabel = newInLabel.trim(),
            outTimeLabel = newOutLabel.trim(),
            workingDurationMinutes = newDurationMinutes.coerceIn(0L, 1440L),
            correctionReason = reason.trim(),
            correctedByUid = uid,
            updatedAt = AppTimestamp(now / 1000L, 0)
        )
        dao.upsert(
            RecordEntity(
                SeagullRepository.COL_ATTENDANCE,
                record.id,
                LocalJsonCodec.encodeAttendance(updated),
                existingDoc?.createdMillis ?: now,
                now
            )
        )
        core.recordAuditLog(
            action = "ATTENDANCE_CORRECT",
            entityType = "AttendanceRecord",
            entityId = record.id,
            summary = "Corrected ${record.employeeName} (${record.dateKey}) to $newStatus. Reason: ${reason.trim()}",
            actorUid = uid,
            actorName = actor.fullName,
            actorRole = actor.role
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "${SeagullRepository.COL_ATTENDANCE}/${record.id}")
        Result.failure(e)
    }

    // --- MARKETING FIELD VISITS ---
    fun observeMarketingVisits(isAdmin: Boolean): Flow<List<MarketingVisit>> =
        dao.observeCollection(SeagullRepository.COL_VISITS).map { rows ->
            val uid = core.activeUid ?: core.currentUserIdProvider().orEmpty()
            rows.map { LocalJsonCodec.decodeVisit(it.id, it.payloadJson) }
                .filter { isAdmin || it.employeeUid == uid }
                .sortedByDescending { it.createdAt?.seconds ?: 0L }
        }

    suspend fun saveMarketingVisit(
        existingId: String?,
        shopName: String,
        ownerName: String,
        mobile: String,
        mobileConsent: Boolean,
        area: String,
        address: String,
        visitDate: String,
        purpose: String,
        discussionNotes: String,
        followUpRequired: Boolean,
        followUpDate: String,
        photoBase64: String,
        optionalLocationText: String,
        actor: StaffMember
    ): Result<Unit> = try {
        val uid = core.requireUserId()
        require(shopName.trim().length >= 2) { "Shop / Business name is required." }
        require(area.trim().length >= 2) { "Area / Locality is required." }
        require(address.trim().length >= 2) { "Shop address or landmark is required." }
        require(purpose.trim().length >= 2) { "Visit purpose is required." }

        val now = System.currentTimeMillis()
        val nowTs = AppTimestamp(now / 1000L, 0)
        val timeLabel = DateFormatUtils.formatTimeLabel()
        val hasPhoto = photoBase64.isNotBlank()
        val safeMobile = if (mobileConsent) mobile.trim() else ""
        val isCreate = existingId.isNullOrBlank()
        val docId = if (isCreate) core.newId() else existingId!!
        val existingDoc = if (!isCreate) dao.getDocument(SeagullRepository.COL_VISITS, docId) else null
        val existing = existingDoc?.let { LocalJsonCodec.decodeVisit(it.id, it.payloadJson) }

        val saved = MarketingVisit(
            id = docId,
            employeeUid = existing?.employeeUid ?: uid,
            employeeStaffId = existing?.employeeStaffId ?: actor.id,
            employeeName = existing?.employeeName ?: actor.fullName,
            shopName = shopName.trim(),
            ownerName = ownerName.trim(),
            mobile = safeMobile,
            mobileConsent = mobileConsent,
            area = area.trim(),
            address = address.trim(),
            visitDate = if (isCreate) visitDate.ifBlank { DateFormatUtils.todayKey() } else (existing?.visitDate ?: visitDate),
            visitTimeLabel = if (isCreate) timeLabel else (existing?.visitTimeLabel ?: timeLabel),
            purpose = purpose.trim(),
            discussionNotes = discussionNotes.trim(),
            followUpRequired = followUpRequired,
            followUpDate = if (followUpRequired) followUpDate.trim() else "",
            hasPhoto = hasPhoto || (existing?.hasPhoto == true),
            photoBase64 = if (hasPhoto) photoBase64 else existing?.photoBase64.orEmpty(),
            optionalLocationText = optionalLocationText.trim(),
            createdAt = existing?.createdAt ?: nowTs,
            updatedAt = nowTs
        )
        dao.upsert(RecordEntity(SeagullRepository.COL_VISITS, docId, LocalJsonCodec.encodeVisit(saved), existingDoc?.createdMillis ?: now, now))

        if (isCreate) {
            core.createNotification(
                targetRole = "ADMIN",
                targetUid = "",
                type = "MARKETING_VISIT",
                title = "New Marketing Visit",
                message = "${actor.fullName} visited ${shopName.trim()} (${area.trim()}) at $timeLabel",
                actorName = actor.fullName
            )
            if (hasPhoto) {
                core.createNotification(
                    targetRole = "ADMIN",
                    targetUid = "",
                    type = "VISIT_PHOTO",
                    title = "Visit Photo Uploaded",
                    message = "Shop photo uploaded for ${shopName.trim()} by ${actor.fullName}",
                    actorName = actor.fullName
                )
            }
        }
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, SeagullRepository.COL_VISITS)
        Result.failure(e)
    }

    suspend fun deleteMarketingVisit(visit: MarketingVisit, actor: StaffMember): Result<Unit> = try {
        val uid = core.requireUserId()
        dao.delete(SeagullRepository.COL_VISITS, visit.id)
        core.recordAuditLog(
            action = "VISIT_DELETE",
            entityType = "MarketingVisit",
            entityId = visit.id,
            summary = "Deleted marketing visit ${visit.shopName} (${visit.area})",
            actorUid = uid,
            actorName = actor.fullName,
            actorRole = actor.role
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.DELETE, "${SeagullRepository.COL_VISITS}/${visit.id}")
        Result.failure(e)
    }

    // --- PAYMENTS ---
    fun observePayments(isAdmin: Boolean): Flow<List<PaymentRecord>> =
        dao.observeCollection(SeagullRepository.COL_PAYMENTS).map { rows ->
            val uid = core.activeUid ?: core.currentUserIdProvider().orEmpty()
            rows.map { LocalJsonCodec.decodePayment(it.id, it.payloadJson) }
                .filter { isAdmin || it.createdByUid == uid }
                .sortedByDescending { it.createdAt?.seconds ?: 0L }
        }

    suspend fun addPaymentEntry(
        customer: Customer,
        amountReceived: Double,
        paymentDate: String,
        mode: PaymentMode,
        referenceNumber: String,
        notes: String,
        actor: StaffMember
    ): Result<PaymentRecord> = try {
        val uid = core.requireUserId()
        require(amountReceived > 0.0) { "Amount received must be greater than zero." }
        val now = System.currentTimeMillis()
        val nowTs = AppTimestamp(now / 1000L, 0)
        val docId = core.newId()
        val rcptNo = "RCP-${DateFormatUtils.todayKey().replace("-", "")}-${docId.take(4).uppercase(Locale.ROOT)}"
        val initialStatus = if (actor.staffRole.isAdmin) VerificationStatus.VERIFIED else VerificationStatus.PENDING
        val record = PaymentRecord(
            id = docId,
            receiptNumber = rcptNo,
            customerId = customer.id,
            customerName = customer.fullName,
            mobile = customer.mobile,
            amountReceived = amountReceived,
            paymentDate = paymentDate.ifBlank { DateFormatUtils.todayKey() },
            paymentMode = mode.name,
            referenceNumber = referenceNumber.trim(),
            notes = notes.trim(),
            verificationStatus = initialStatus.name,
            verifiedByUid = if (actor.staffRole.isAdmin) uid else "",
            verifiedByName = if (actor.staffRole.isAdmin) actor.fullName else "",
            createdByUid = uid,
            createdByName = actor.fullName,
            createdAt = nowTs,
            updatedAt = nowTs
        )
        dao.upsert(RecordEntity(SeagullRepository.COL_PAYMENTS, docId, LocalJsonCodec.encodePayment(record), now, now))
        core.createNotification(
            targetRole = "ADMIN",
            targetUid = "",
            type = "PAYMENT_SUBMITTED",
            title = "Payment Entry Submitted",
            message = "${DateFormatUtils.formatInr(amountReceived)} from ${customer.fullName} (${mode.label}) by ${actor.fullName}",
            actorName = actor.fullName
        )
        core.recordAuditLog(
            action = "PAYMENT_CREATE",
            entityType = "PaymentRecord",
            entityId = docId,
            summary = "Payment $rcptNo: ${DateFormatUtils.formatInr(amountReceived)} from ${customer.fullName} (${mode.label})",
            actorUid = uid,
            actorName = actor.fullName,
            actorRole = actor.role
        )
        Result.success(record)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, SeagullRepository.COL_PAYMENTS)
        Result.failure(e)
    }

    suspend fun verifyPayment(payment: PaymentRecord, newStatus: VerificationStatus, actor: StaffMember): Result<Unit> = try {
        val uid = core.requireUserId()
        val now = System.currentTimeMillis()
        val existingDoc = dao.getDocument(SeagullRepository.COL_PAYMENTS, payment.id)
        val updated = payment.copy(
            verificationStatus = newStatus.name,
            verifiedByUid = uid,
            verifiedByName = actor.fullName,
            updatedAt = AppTimestamp(now / 1000L, 0)
        )
        dao.upsert(RecordEntity(SeagullRepository.COL_PAYMENTS, payment.id, LocalJsonCodec.encodePayment(updated), existingDoc?.createdMillis ?: now, now))
        core.recordAuditLog(
            action = "PAYMENT_VERIFY",
            entityType = "PaymentRecord",
            entityId = payment.id,
            summary = "Marked payment ${payment.receiptNumber} as ${newStatus.label}",
            actorUid = uid,
            actorName = actor.fullName,
            actorRole = actor.role
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "${SeagullRepository.COL_PAYMENTS}/${payment.id}")
        Result.failure(e)
    }

    // --- NOTIFICATIONS, AUDIT LOGS, BACKUPS ---
    fun observeNotifications(isAdmin: Boolean): Flow<List<AppNotification>> =
        dao.observeCollection(SeagullRepository.COL_NOTIFICATIONS).map { rows ->
            val uid = core.activeUid ?: core.currentUserIdProvider().orEmpty()
            rows.map { LocalJsonCodec.decodeNotification(it.id, it.payloadJson) }
                .filter { isAdmin || it.targetUid == uid || it.targetRole == "ALL" || it.targetRole == "EMPLOYEE" }
                .sortedByDescending { it.createdAt?.seconds ?: 0L }
        }

    suspend fun markNotificationRead(notification: AppNotification): Result<Unit> = try {
        val uid = core.requireUserId()
        if (uid in notification.readByUids) return Result.success(Unit)
        val now = System.currentTimeMillis()
        val existingDoc = dao.getDocument(SeagullRepository.COL_NOTIFICATIONS, notification.id)
        val updated = notification.copy(
            readByUids = (notification.readByUids + uid).distinct().take(25),
            updatedAt = AppTimestamp(now / 1000L, 0)
        )
        dao.upsert(RecordEntity(SeagullRepository.COL_NOTIFICATIONS, notification.id, LocalJsonCodec.encodeNotification(updated), existingDoc?.createdMillis ?: now, now))
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "${SeagullRepository.COL_NOTIFICATIONS}/${notification.id}")
        Result.failure(e)
    }

    fun observeAuditLogs(): Flow<List<AuditLog>> =
        dao.observeCollection(SeagullRepository.COL_AUDIT_LOGS).map { rows ->
            rows.map { LocalJsonCodec.decodeAuditLog(it.id, it.payloadJson) }
                .sortedByDescending { it.createdAt?.seconds ?: 0L }
        }

    fun observeBackups(): Flow<List<BackupRecord>> =
        dao.observeCollection(SeagullRepository.COL_BACKUPS).map { rows ->
            rows.map { LocalJsonCodec.decodeBackupRecord(it.id, it.payloadJson) }
                .sortedByDescending { it.createdAt?.seconds ?: 0L }
        }

    suspend fun logBackupEvent(label: String, summary: String, type: String, actor: StaffMember): Result<Unit> = try {
        val uid = core.requireUserId()
        val now = System.currentTimeMillis()
        val nowTs = AppTimestamp(now / 1000L, 0)
        val id = core.newId()
        val record = BackupRecord(
            id = id,
            backupLabel = label.take(140),
            recordCountsSummary = summary.take(400),
            backupType = type,
            createdByUid = uid,
            createdByName = actor.fullName,
            createdAt = nowTs
        )
        dao.upsert(RecordEntity(SeagullRepository.COL_BACKUPS, id, LocalJsonCodec.encodeBackupRecord(record), now, now))
        val cfgDoc = dao.getDocument(SeagullRepository.COL_COMPANY_CONFIG, "main")
        if (cfgDoc != null) {
            val cfg = LocalJsonCodec.decodeCompanyConfig(cfgDoc.id, cfgDoc.payloadJson)
            val updatedCfg = cfg.copy(lastBackupAt = nowTs, updatedAt = nowTs)
            dao.upsert(RecordEntity(SeagullRepository.COL_COMPANY_CONFIG, "main", LocalJsonCodec.encodeCompanyConfig(updatedCfg), cfgDoc.createdMillis, now))
        }
        core.recordAuditLog(
            action = if (type == "RESTORE") "RESTORE" else "BACKUP_EXPORT",
            entityType = "BackupRecord",
            entityId = id,
            summary = "$label • $summary",
            actorUid = uid,
            actorName = actor.fullName,
            actorRole = actor.role
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, SeagullRepository.COL_BACKUPS)
        Result.failure(e)
    }
}
