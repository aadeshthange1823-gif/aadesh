package com.example.data

import org.json.JSONArray
import org.json.JSONObject

object LocalJsonCodec {
    private fun JSONObject.putTs(key: String, ts: AppTimestamp?) {
        if (ts != null) put(key, ts.seconds)
    }

    private fun JSONObject.optTs(key: String): AppTimestamp? =
        if (has(key) && !isNull(key)) AppTimestamp(optLong(key, 0L), 0) else null

    fun encodeCompanyConfig(c: CompanyConfig): String = JSONObject().apply {
        put("id", c.id)
        put("companyName", c.companyName)
        put("publicName", c.publicName)
        put("contactPhone", c.contactPhone)
        put("ownerUid", c.ownerUid)
        put("ownerEmail", c.ownerEmail)
        put("setupCompleted", c.setupCompleted)
        put("preferredLanguage", c.preferredLanguage)
        putTs("lastBackupAt", c.lastBackupAt)
        putTs("createdAt", c.createdAt)
        putTs("updatedAt", c.updatedAt)
    }.toString()

    fun decodeCompanyConfig(id: String, json: String): CompanyConfig {
        val o = JSONObject(json)
        return CompanyConfig(
            id = id,
            companyName = o.optString("companyName", "SEAGULL ENTERPRISES PRIVATE FINANCE"),
            publicName = o.optString("publicName", "SANTOSH . S. HARCHANDE"),
            contactPhone = o.optString("contactPhone", "9867365562"),
            ownerUid = o.optString("ownerUid"),
            ownerEmail = o.optString("ownerEmail"),
            setupCompleted = o.optBoolean("setupCompleted", false),
            preferredLanguage = o.optString("preferredLanguage", "BOTH"),
            lastBackupAt = o.optTs("lastBackupAt"),
            createdAt = o.optTs("createdAt"),
            updatedAt = o.optTs("updatedAt")
        )
    }

    fun encodeStaff(s: StaffMember): String = JSONObject().apply {
        put("id", s.id)
        put("username", s.username)
        put("fullName", s.fullName)
        put("role", s.role)
        put("googleEmail", s.googleEmail)
        put("authUid", s.authUid)
        put("mobile", s.mobile)
        put("designation", s.designation)
        put("fieldMarketing", s.fieldMarketing)
        put("active", s.active)
        put("canGenerateAgreement", s.canGenerateAgreement)
        put("canEditOwnVisit", s.canEditOwnVisit)
        put("canViewAllCustomers", s.canViewAllCustomers)
        put("passwordHash", s.passwordHash)
        put("passwordSalt", s.passwordSalt)
        put("createdByUid", s.createdByUid)
        putTs("createdAt", s.createdAt)
        putTs("updatedAt", s.updatedAt)
    }.toString()

    fun decodeStaff(id: String, json: String): StaffMember {
        val o = JSONObject(json)
        return StaffMember(
            id = id,
            username = o.optString("username"),
            fullName = o.optString("fullName"),
            role = o.optString("role", StaffRole.EMPLOYEE.name),
            googleEmail = o.optString("googleEmail"),
            authUid = o.optString("authUid", id),
            mobile = o.optString("mobile"),
            designation = o.optString("designation"),
            fieldMarketing = o.optBoolean("fieldMarketing", false),
            active = o.optBoolean("active", true),
            canGenerateAgreement = o.optBoolean("canGenerateAgreement", false),
            canEditOwnVisit = o.optBoolean("canEditOwnVisit", false),
            canViewAllCustomers = o.optBoolean("canViewAllCustomers", false),
            passwordHash = o.optString("passwordHash"),
            passwordSalt = o.optString("passwordSalt"),
            createdByUid = o.optString("createdByUid"),
            createdAt = o.optTs("createdAt"),
            updatedAt = o.optTs("updatedAt")
        )
    }

    fun encodeCustomer(c: Customer): String = JSONObject().apply {
        put("id", c.id)
        put("fullName", c.fullName)
        put("mobile", c.mobile)
        put("address", c.address)
        put("vehicleNumber", c.vehicleNumber)
        put("vehicleDetails", c.vehicleDetails)
        put("financeCategory", c.financeCategory)
        put("notes", c.notes)
        put("assignedEmployeeUid", c.assignedEmployeeUid)
        put("createdByUid", c.createdByUid)
        put("createdByName", c.createdByName)
        putTs("createdAt", c.createdAt)
        putTs("updatedAt", c.updatedAt)
    }.toString()

    fun decodeCustomer(id: String, json: String): Customer {
        val o = JSONObject(json)
        return Customer(
            id = id,
            fullName = o.optString("fullName"),
            mobile = o.optString("mobile"),
            address = o.optString("address"),
            vehicleNumber = o.optString("vehicleNumber"),
            vehicleDetails = o.optString("vehicleDetails"),
            financeCategory = o.optString("financeCategory", FinanceCategory.PRIVATE_FINANCE.name),
            notes = o.optString("notes"),
            assignedEmployeeUid = o.optString("assignedEmployeeUid"),
            createdByUid = o.optString("createdByUid"),
            createdByName = o.optString("createdByName"),
            createdAt = o.optTs("createdAt"),
            updatedAt = o.optTs("updatedAt")
        )
    }

    fun encodeEnquiry(e: Enquiry): String = JSONObject().apply {
        put("id", e.id)
        put("customerName", e.customerName)
        put("mobile", e.mobile)
        put("serviceRequired", e.serviceRequired)
        put("enquiryDate", e.enquiryDate)
        put("followUpDate", e.followUpDate)
        put("notes", e.notes)
        put("assignedEmployeeUid", e.assignedEmployeeUid)
        put("assignedEmployeeName", e.assignedEmployeeName)
        put("status", e.status)
        put("createdByUid", e.createdByUid)
        put("createdByName", e.createdByName)
        putTs("createdAt", e.createdAt)
        putTs("updatedAt", e.updatedAt)
    }.toString()

    fun decodeEnquiry(id: String, json: String): Enquiry {
        val o = JSONObject(json)
        return Enquiry(
            id = id,
            customerName = o.optString("customerName"),
            mobile = o.optString("mobile"),
            serviceRequired = o.optString("serviceRequired", FinanceCategory.PRIVATE_FINANCE.name),
            enquiryDate = o.optString("enquiryDate"),
            followUpDate = o.optString("followUpDate"),
            notes = o.optString("notes"),
            assignedEmployeeUid = o.optString("assignedEmployeeUid"),
            assignedEmployeeName = o.optString("assignedEmployeeName"),
            status = o.optString("status", EnquiryStatus.NEW.name),
            createdByUid = o.optString("createdByUid"),
            createdByName = o.optString("createdByName"),
            createdAt = o.optTs("createdAt"),
            updatedAt = o.optTs("updatedAt")
        )
    }

    fun encodeDraft(d: AgreementDraft): String = JSONObject().apply {
        put("id", d.id)
        put("title", d.title)
        put("bodyText", d.bodyText)
        put("updatedByUid", d.updatedByUid)
        put("updatedByName", d.updatedByName)
        putTs("createdAt", d.createdAt)
        putTs("updatedAt", d.updatedAt)
    }.toString()

    fun decodeDraft(id: String, json: String): AgreementDraft {
        val o = JSONObject(json)
        return AgreementDraft(
            id = id,
            title = o.optString("title", "Master Security Agreement Draft"),
            bodyText = o.optString("bodyText"),
            updatedByUid = o.optString("updatedByUid"),
            updatedByName = o.optString("updatedByName"),
            createdAt = o.optTs("createdAt"),
            updatedAt = o.optTs("updatedAt")
        )
    }

    fun encodeAgreement(a: AgreementRecord): String = JSONObject().apply {
        put("id", a.id)
        put("agreementNumber", a.agreementNumber)
        put("customerId", a.customerId)
        put("customerName", a.customerName)
        put("mobile", a.mobile)
        put("vehicleNumber", a.vehicleNumber)
        put("financeCategory", a.financeCategory)
        put("agreementDate", a.agreementDate)
        put("renderedContent", a.renderedContent)
        put("createdByUid", a.createdByUid)
        put("createdByName", a.createdByName)
        putTs("createdAt", a.createdAt)
        putTs("updatedAt", a.updatedAt)
    }.toString()

    fun decodeAgreement(id: String, json: String): AgreementRecord {
        val o = JSONObject(json)
        return AgreementRecord(
            id = id,
            agreementNumber = o.optString("agreementNumber"),
            customerId = o.optString("customerId"),
            customerName = o.optString("customerName"),
            mobile = o.optString("mobile"),
            vehicleNumber = o.optString("vehicleNumber"),
            financeCategory = o.optString("financeCategory", FinanceCategory.PRIVATE_FINANCE.name),
            agreementDate = o.optString("agreementDate"),
            renderedContent = o.optString("renderedContent"),
            createdByUid = o.optString("createdByUid"),
            createdByName = o.optString("createdByName"),
            createdAt = o.optTs("createdAt"),
            updatedAt = o.optTs("updatedAt")
        )
    }

    fun encodeAttendance(a: AttendanceRecord): String = JSONObject().apply {
        put("id", a.id)
        put("employeeUid", a.employeeUid)
        put("employeeStaffId", a.employeeStaffId)
        put("employeeName", a.employeeName)
        put("employeeRole", a.employeeRole)
        put("dateKey", a.dateKey)
        put("inTimeMillis", a.inTimeMillis)
        put("outTimeMillis", a.outTimeMillis)
        put("inTimeLabel", a.inTimeLabel)
        put("outTimeLabel", a.outTimeLabel)
        put("status", a.status)
        put("lateArrival", a.lateArrival)
        put("workingDurationMinutes", a.workingDurationMinutes)
        put("correctionReason", a.correctionReason)
        put("correctedByUid", a.correctedByUid)
        putTs("createdAt", a.createdAt)
        putTs("updatedAt", a.updatedAt)
    }.toString()

    fun decodeAttendance(id: String, json: String): AttendanceRecord {
        val o = JSONObject(json)
        return AttendanceRecord(
            id = id,
            employeeUid = o.optString("employeeUid"),
            employeeStaffId = o.optString("employeeStaffId"),
            employeeName = o.optString("employeeName"),
            employeeRole = o.optString("employeeRole", StaffRole.EMPLOYEE.name),
            dateKey = o.optString("dateKey"),
            inTimeMillis = o.optLong("inTimeMillis", 0L),
            outTimeMillis = o.optLong("outTimeMillis", 0L),
            inTimeLabel = o.optString("inTimeLabel"),
            outTimeLabel = o.optString("outTimeLabel"),
            status = o.optString("status", "IN"),
            lateArrival = o.optBoolean("lateArrival", false),
            workingDurationMinutes = o.optLong("workingDurationMinutes", 0L),
            correctionReason = o.optString("correctionReason"),
            correctedByUid = o.optString("correctedByUid"),
            createdAt = o.optTs("createdAt"),
            updatedAt = o.optTs("updatedAt")
        )
    }

    fun encodeVisit(v: MarketingVisit): String = JSONObject().apply {
        put("id", v.id)
        put("employeeUid", v.employeeUid)
        put("employeeStaffId", v.employeeStaffId)
        put("employeeName", v.employeeName)
        put("shopName", v.shopName)
        put("ownerName", v.ownerName)
        put("mobile", v.mobile)
        put("mobileConsent", v.mobileConsent)
        put("area", v.area)
        put("address", v.address)
        put("visitDate", v.visitDate)
        put("visitTimeLabel", v.visitTimeLabel)
        put("purpose", v.purpose)
        put("discussionNotes", v.discussionNotes)
        put("followUpRequired", v.followUpRequired)
        put("followUpDate", v.followUpDate)
        put("hasPhoto", v.hasPhoto)
        put("photoBase64", v.photoBase64)
        put("optionalLocationText", v.optionalLocationText)
        putTs("createdAt", v.createdAt)
        putTs("updatedAt", v.updatedAt)
    }.toString()

    fun decodeVisit(id: String, json: String): MarketingVisit {
        val o = JSONObject(json)
        return MarketingVisit(
            id = id,
            employeeUid = o.optString("employeeUid"),
            employeeStaffId = o.optString("employeeStaffId"),
            employeeName = o.optString("employeeName"),
            shopName = o.optString("shopName"),
            ownerName = o.optString("ownerName"),
            mobile = o.optString("mobile"),
            mobileConsent = o.optBoolean("mobileConsent", false),
            area = o.optString("area"),
            address = o.optString("address"),
            visitDate = o.optString("visitDate"),
            visitTimeLabel = o.optString("visitTimeLabel"),
            purpose = o.optString("purpose"),
            discussionNotes = o.optString("discussionNotes"),
            followUpRequired = o.optBoolean("followUpRequired", false),
            followUpDate = o.optString("followUpDate"),
            hasPhoto = o.optBoolean("hasPhoto", false),
            photoBase64 = o.optString("photoBase64"),
            optionalLocationText = o.optString("optionalLocationText"),
            createdAt = o.optTs("createdAt"),
            updatedAt = o.optTs("updatedAt")
        )
    }

    fun encodePayment(p: PaymentRecord): String = JSONObject().apply {
        put("id", p.id)
        put("receiptNumber", p.receiptNumber)
        put("customerId", p.customerId)
        put("customerName", p.customerName)
        put("mobile", p.mobile)
        put("amountReceived", p.amountReceived)
        put("paymentDate", p.paymentDate)
        put("paymentMode", p.paymentMode)
        put("referenceNumber", p.referenceNumber)
        put("notes", p.notes)
        put("verificationStatus", p.verificationStatus)
        put("verifiedByUid", p.verifiedByUid)
        put("verifiedByName", p.verifiedByName)
        put("createdByUid", p.createdByUid)
        put("createdByName", p.createdByName)
        putTs("createdAt", p.createdAt)
        putTs("updatedAt", p.updatedAt)
    }.toString()

    fun decodePayment(id: String, json: String): PaymentRecord {
        val o = JSONObject(json)
        return PaymentRecord(
            id = id,
            receiptNumber = o.optString("receiptNumber"),
            customerId = o.optString("customerId"),
            customerName = o.optString("customerName"),
            mobile = o.optString("mobile"),
            amountReceived = o.optDouble("amountReceived", 0.0),
            paymentDate = o.optString("paymentDate"),
            paymentMode = o.optString("paymentMode", PaymentMode.CASH.name),
            referenceNumber = o.optString("referenceNumber"),
            notes = o.optString("notes"),
            verificationStatus = o.optString("verificationStatus", VerificationStatus.PENDING.name),
            verifiedByUid = o.optString("verifiedByUid"),
            verifiedByName = o.optString("verifiedByName"),
            createdByUid = o.optString("createdByUid"),
            createdByName = o.optString("createdByName"),
            createdAt = o.optTs("createdAt"),
            updatedAt = o.optTs("updatedAt")
        )
    }

    fun encodeNotification(n: AppNotification): String = JSONObject().apply {
        put("id", n.id)
        put("targetRole", n.targetRole)
        put("targetUid", n.targetUid)
        put("type", n.type)
        put("title", n.title)
        put("message", n.message)
        put("actorName", n.actorName)
        put("dateLabel", n.dateLabel)
        put("timeLabel", n.timeLabel)
        put("readByUids", JSONArray(n.readByUids))
        putTs("createdAt", n.createdAt)
        putTs("updatedAt", n.updatedAt)
    }.toString()

    fun decodeNotification(id: String, json: String): AppNotification {
        val o = JSONObject(json)
        val arr = o.optJSONArray("readByUids")
        val reads = buildList {
            if (arr != null) {
                for (i in 0 until arr.length()) add(arr.optString(i))
            }
        }
        return AppNotification(
            id = id,
            targetRole = o.optString("targetRole", "ADMIN"),
            targetUid = o.optString("targetUid"),
            type = o.optString("type", "INFO"),
            title = o.optString("title"),
            message = o.optString("message"),
            actorName = o.optString("actorName"),
            dateLabel = o.optString("dateLabel"),
            timeLabel = o.optString("timeLabel"),
            readByUids = reads,
            createdAt = o.optTs("createdAt"),
            updatedAt = o.optTs("updatedAt")
        )
    }

    fun encodeAuditLog(a: AuditLog): String = JSONObject().apply {
        put("id", a.id)
        put("action", a.action)
        put("entityType", a.entityType)
        put("entityId", a.entityId)
        put("summary", a.summary)
        put("actorUid", a.actorUid)
        put("actorName", a.actorName)
        put("actorRole", a.actorRole)
        putTs("createdAt", a.createdAt)
    }.toString()

    fun decodeAuditLog(id: String, json: String): AuditLog {
        val o = JSONObject(json)
        return AuditLog(
            id = id,
            action = o.optString("action"),
            entityType = o.optString("entityType"),
            entityId = o.optString("entityId"),
            summary = o.optString("summary"),
            actorUid = o.optString("actorUid"),
            actorName = o.optString("actorName"),
            actorRole = o.optString("actorRole"),
            createdAt = o.optTs("createdAt")
        )
    }

    fun encodeBackupRecord(b: BackupRecord): String = JSONObject().apply {
        put("id", b.id)
        put("backupLabel", b.backupLabel)
        put("recordCountsSummary", b.recordCountsSummary)
        put("backupType", b.backupType)
        put("createdByUid", b.createdByUid)
        put("createdByName", b.createdByName)
        putTs("createdAt", b.createdAt)
    }.toString()

    fun decodeBackupRecord(id: String, json: String): BackupRecord {
        val o = JSONObject(json)
        return BackupRecord(
            id = id,
            backupLabel = o.optString("backupLabel"),
            recordCountsSummary = o.optString("recordCountsSummary"),
            backupType = o.optString("backupType", "MANUAL_EXPORT"),
            createdByUid = o.optString("createdByUid"),
            createdByName = o.optString("createdByName"),
            createdAt = o.optTs("createdAt")
        )
    }
}
