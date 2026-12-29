package app.chobkhat.data.sms

import org.junit.Assert.*
import org.junit.Test

class BankSmsAnalyzerTest {
    @Test fun sepahDepositUsesSepahTemplate() {
        val parsed = BankSmsAnalyzer.analyze("100", "بانک سپه\nواریز:3,600,000ریال\nحساب:20303320108\nمانده:3,683,042\n5/15-13:17\nاز سپرده: 20303320108", "sepah")
        assertNotNull(parsed)
        assertEquals("income", parsed!!.kind)
        assertEquals(3_600_000L, parsed.amountMinor)
        assertEquals(3_683_042L, parsed.balanceAfterMinor)
        assertEquals("20303320108", parsed.accountNumber)
    }

    @Test fun sepahWithdrawalUsesExactWithdrawalField() {
        val parsed = BankSmsAnalyzer.analyze("100", "بانک سپه\nبرداشت:4,121,000\nحساب :20303320108\nمانده:7,736,506\n9/14-20:15", "sepah")
        assertNotNull(parsed)
        assertEquals("expense", parsed!!.kind)
        assertEquals(4_121_000L, parsed.amountMinor)
    }

    @Test fun sepahGroupPaymentWithDepositWordingIsIncome() {
        val parsed = BankSmsAnalyzer.analyze("100", "بانک سپه\nپرداخت گروهی\nحساب:20303320108\nمبلغ:6,000,000\nمانده:6,035,959\nزمان:1405/5/29\nواریز گروهی یارانه مرحله 186", "sepah")
        assertNotNull(parsed)
        assertEquals("income", parsed!!.kind)
        assertEquals(6_000_000L, parsed.amountMinor)
    }

    @Test fun sepahOtpIsNotTransaction() {
        assertNull(BankSmsAnalyzer.analyze("100", "بانک سپه\nپرداخت\nمبلغ 5,220,000 ریال\nرمز: 123456\nاعتبار 01:46:01", "sepah"))
    }

    @Test fun genericRecognizesExplicitWithdrawalOnly() {
        val parsed = BankSmsAnalyzer.analyze("100", "برداشت از حساب مبلغ 850,000 ریال مانده 2,000,000", null)
        assertNotNull(parsed)
        assertEquals("generic", parsed!!.provider)
        assertEquals("expense", parsed.kind)
        assertEquals(850_000L, parsed.amountMinor)
    }

    @Test fun genericIgnoresOtpWithoutBalance() {
        assertNull(BankSmsAnalyzer.analyze("100", "خرید مبلغ 300,000 ریال رمز پویا 123456 اعتبار 12:00", null))
    }

    @Test fun bluUsesDedicatedProvider() {
        val parsed = BankSmsAnalyzer.analyze("notification:blu", "برداشت از حساب مبلغ 125,000 ریال مانده 500,000", null)
        assertNotNull(parsed)
        assertEquals("blu", parsed!!.provider)
        assertEquals("expense", parsed.kind)
    }

    @Test fun bluLegacyNotificationPhraseRecognizesWithdrawal() {
        val parsed = BankSmsAnalyzer.analyze(
            "notification:blu",
            "بلو\\nبرداشت پول\\nحمید عزیز، 1,300,000 ریال از حساب شما پرید\\nموجودی: 3,234,807 ریال\\n13:54\\n1405.09.24",
            null
        )
        assertNotNull(parsed)
        assertEquals("blu", parsed!!.provider)
        assertEquals("expense", parsed.kind)
        assertEquals(1_300_000L, parsed.amountMinor)
        assertEquals(3_234_807L, parsed.balanceAfterMinor)
    }

    @Test fun bluTransferPhrasePassesFirstStageClassifier() {
        assertEquals(
            SmsMessageClass.TRANSACTION_CANDIDATE,
            SmsMessageClassifier.classify(
                "notification:blu",
                "بلو\\nانتقال پل\\n100,000,000 ریال از حساب شما پرید\\nموجودی: 4,534,807 ریال"
            )
        )
    }

    @Test fun bluLegacyTransferNotificationIsWithdrawalWhenMoneyLeavesAccount() {
        val parsed = BankSmsAnalyzer.analyze(
            "notification:blu",
            "بلو\\nانتقال پل\\nحمید عزیز، 100,000,000 ریال از حساب شما پرید\\nموجودی: 4,534,807 ریال",
            null
        )
        assertNotNull(parsed)
        assertEquals("expense", parsed!!.kind)
        assertEquals(100_000_000L, parsed.amountMinor)
    }

    @Test fun bluLegacyNotificationDoesNotMistakeDateForAmount() {
        val parsed = BankSmsAnalyzer.analyze(
            "notification:blu",
            "بلو\\nبرداشت پول\\nتاریخ 1405/09/24\\nمبلغ 1,300,000 ریال از حساب شما پرید\\nموجودی: 3,234,807 ریال",
            null
        )
        assertNotNull(parsed)
        assertEquals(1_300_000L, parsed!!.amountMinor)
        assertEquals("expense", parsed.kind)
    }

    @Test fun bluLegacyDepositPhraseRecognizesIncome() {
        val parsed = BankSmsAnalyzer.analyze(
            "notification:blu",
            "بلو\\nواریز وجه\\n2,500,000 ریال به حساب شما نشست\\nموجودی: 5,000,000 ریال",
            null
        )
        assertNotNull(parsed)
        assertEquals("income", parsed!!.kind)
        assertEquals(2_500_000L, parsed.amountMinor)
        assertEquals(5_000_000L, parsed.balanceAfterMinor)
    } 
    @Test fun sepahLoginNotificationIsNotATransaction() {
        assertNull(BankSmsAnalyzer.analyze("100", "بانک سپه\nورود به موبايل بانک\n1405/10/2\n19:37", "sepah"))
    }

    @Test fun sepahCardAuthorizationOtpIsNotATransaction() {
        assertNull(BankSmsAnalyzer.analyze(
            "100",
            "بانک سپه\n621986*5174 انتقال\nمبلغ 3,600,000 ريال\nرمز: 123456\n@ebank.banksepah.ir\nاعتبار 13:18:50",
            "sepah"
        ))
    }

    @Test fun sepahUnknownBankNoticeIsNotATransaction() {
        assertNull(BankSmsAnalyzer.analyze("100", "بانک سپه\nاعلان خدمات بانکی و ورود به موبايل بانک", "sepah"))
    }

    @Test fun genericIgnoresMobileOperatorInternetPackageAdvertisementWithAmount() {
        assertNull(BankSmsAnalyzer.analyze(
            "9000",
            "همراه اول: بسته اینترنت ۱۰ گیگابایتی با مبلغ ۱۲۰,۰۰۰ ریال فقط امروز",
            null
        ))
    }

    @Test fun genericIgnoresBankingPasswordMessageEvenWhenItContainsAnAmount() {
        assertNull(BankSmsAnalyzer.analyze(
            "100",
            "رمز بانکی شما ۱۲۳۴۵۶ است؛ مبلغ تراکنش ۵۰۰,۰۰۰ ریال",
            null
        ))
    }

    @Test fun genericIgnoresTelephoneBillPaymentNotice() {
        assertNull(BankSmsAnalyzer.analyze(
            "3000",
            "قبض تلفن شما به مبلغ ۲۵۰,۰۰۰ ریال صادر شد. شناسه قبض ۱۲۳۴۵",
            null
        ))
    }

    @Test fun genericIgnoresSimCardTopUpNotice() {
        assertNull(BankSmsAnalyzer.analyze(
            "3000",
            "شارژ سیم کارت شما به مبلغ ۱۰۰,۰۰۰ ریال با موفقیت انجام شد",
            null
        ))
    }

    @Test fun genericIgnoresInternetPackagePurchaseNotice() {
        assertNull(BankSmsAnalyzer.analyze(
            "3000",
            "خرید بسته اینترنت به مبلغ ۸۰,۰۰۰ ریال انجام شد",
            null
        ))
    }

    @Test fun genericIgnoresUtilityBillPaymentNotice() {
        assertNull(BankSmsAnalyzer.analyze(
            "3000",
            "پرداخت قبض برق به مبلغ ۷۵۰,۰۰۰ ریال ثبت شد",
            null
        ))
    }

    @Test fun genericRecognizesInternetCardPurchaseWhenBankEvidenceExists() {
        val parsed = BankSmsAnalyzer.analyze(
            "100",
            "خرید اینترنتی مبلغ ۸۰,۰۰۰ ریال کارت ۶۲۱۹۸۶******۱۲۳۴ مانده ۴۰۰,۰۰۰ ریال",
            null
        )
        assertNotNull(parsed)
        assertEquals("expense", parsed!!.kind)
        assertEquals(80_000L, parsed.amountMinor)
    }

    @Test fun genericStillRecognizesBankTransferWithBalance() {
        val parsed = BankSmsAnalyzer.analyze(
            "100",
            "بانک نمونه: برداشت از حساب مبلغ ۸۵۰,۰۰۰ ریال مانده ۲,۰۰۰,۰۰۰ ریال",
            null
        )
        assertNotNull(parsed)
        assertEquals("expense", parsed!!.kind)
        assertEquals(850_000L, parsed.amountMinor)
    }



    @Test fun genericRejectsBareDepositColonWithoutBankEvidence() {
        assertNull(BankSmsAnalyzer.analyze("100", "واریز: ۳,۶۰۰,۰۰۰ ریال", null))
    }

    @Test fun genericRejectsAmountWithoutLedgerVerb() {
        assertNull(BankSmsAnalyzer.analyze("100", "مبلغ ۳,۶۰۰,۰۰۰ ریال مانده ۵,۰۰۰,۰۰۰ ریال", null))
    }

    @Test fun genericRejectsFailedTransactionEvenWhenItHasBankEvidence() {
        assertNull(BankSmsAnalyzer.analyze(
            "100",
            "بانک نمونه برداشت از حساب مبلغ ۸۵۰,۰۰۰ ریال انجام نشد",
            null
        ))
    }

    @Test fun genericRejectsCarrierPackageAdvertisementEvenWhenItContainsAmount() {
        assertNull(BankSmsAnalyzer.analyze(
            "MCI",
            "همراه اول بسته اینترنت ۱۰ گیگابایتی با مبلغ ۱۲۰,۰۰۰ ریال فقط امروز",
            null
        ))
    }

    @Test fun genericAcceptsDebitWithExplicitAccountAndBalanceEvidence() {
        val parsed = BankSmsAnalyzer.analyze(
            "100",
            "برداشت از حساب مبلغ ۸۵۰,۰۰۰ ریال مانده ۲,۰۰۰,۰۰۰ ریال",
            null
        )
        assertNotNull(parsed)
        assertEquals("expense", parsed!!.kind)
        assertEquals(850_000L, parsed.amountMinor)
    }

    @Test fun genericDoesNotRejectBankTransactionBecauseDescriptionContainsChargeWord() {
        val parsed = BankSmsAnalyzer.analyze(
            "100",
            "برداشت از حساب مبلغ ۱۰۰,۰۰۰ ریال بابت شارژ کیف پول مانده ۹۰۰,۰۰۰ ریال",
            null
        )
        assertNotNull(parsed)
        assertEquals("expense", parsed!!.kind)
    }

    @Test fun sepahRejectsNonCanonicalDepositWithoutColon() {
        assertNull(BankSmsAnalyzer.analyze(
            "100",
            "بانک سپه واریز ۳,۶۰۰,۰۰۰ ریال حساب:۲۰۳۰۳۳۲۰۱۰۸ مانده:۵,۰۰۰,۰۰۰",
            "sepah"
        ))
    }

    @Test fun classifierSeparatesOtpSecurityAndUnknownMessages() {
        assertEquals(
            SmsMessageClass.OTP,
            SmsMessageClassifier.classify("100", "رمز پویا: ۱۲۳۴۵۶")
        )
        assertEquals(
            SmsMessageClass.SECURITY,
            SmsMessageClassifier.classify("100", "ورود به موبایل بانک با موفقیت انجام شد")
        )
        assertEquals(
            SmsMessageClass.UNKNOWN,
            SmsMessageClassifier.classify("100", "واریز: ۳۰۰,۰۰۰ ریال")
        )
    }

}
