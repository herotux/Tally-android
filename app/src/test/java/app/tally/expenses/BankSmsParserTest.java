package app.tally.expenses;

import org.junit.Test;
import static org.junit.Assert.*;

public class BankSmsParserTest {
    @Test public void parsesPersianDigitsAndRial() {
        BankSmsParser.Parsed p = BankSmsParser.parse(
                "بانک ملت\nواریز: ۱۲٬۳۴۵٬۰۰۰ ریال\nمانده: ۴۰٬۰۰۰٬۰۰۰ ریال\n۱۴۰۵/۰۷/۲۲");
        assertNotNull(p);
        assertEquals("income", p.type);
        assertEquals(12345000L, p.amountRial);
        assertEquals("ملت", p.bank);
    }
    @Test public void convertsTomanToRial() {
        BankSmsParser.Parsed p = BankSmsParser.parse(
                "بانک سامان\nخرید از فروشگاه نمونه\nمبلغ: ۵۰۰٬۰۰۰ تومان\nمانده: ۲٬۰۰۰٬۰۰۰ تومان");
        assertNotNull(p);
        assertEquals("expense", p.type);
        assertEquals(5000000L, p.amountRial);
    }
    @Test public void usesTrailingMinusWhenDirectionWordIsMissing() {
        BankSmsParser.Parsed p = BankSmsParser.parse(
                "بانک ملی\nمبلغ: ۲۵۰٬۰۰۰- ریال\nمانده: ۱٬۰۰۰٬۰۰۰ ریال");
        assertNotNull(p);
        assertEquals("expense", p.type);
        assertEquals(250000L, p.amountRial);
    }
    @Test public void usesSignWhenNoDirectionKeywordExists() {
        BankSmsParser.Parsed p = BankSmsParser.parse("۲۵۰٬۰۰۰- ریال");
        assertNotNull(p);
        assertEquals("expense", p.type);
        assertEquals(250000L, p.amountRial);
    }

    @Test public void recognizesEnglishBankNameAndRialUnit() {
        BankSmsParser.Parsed p = BankSmsParser.parse("Bank Mellat\\nDeposit 250,000 IRR");
        assertNotNull(p);
        assertEquals("income", p.type);
        assertEquals(250000L, p.amountRial);
        assertEquals("Mellat", p.bank);
    }

    @Test public void convertsEnglishTomanUnit() {
        BankSmsParser.Parsed p = BankSmsParser.parse("Bank Saman\\nPurchase 25,000 Tomans");
        assertNotNull(p);
        assertEquals("expense", p.type);
        assertEquals(250000L, p.amountRial);
    }

    @Test public void ignoresOneTimePasswords() {
        assertNull(BankSmsParser.parse("رمز پویا بانک ملت: ۱۲۳۴۵۶"));
        assertNull(BankSmsParser.parse("کد تأیید تراکنش 123456"));
    }
    @Test public void acceptsMissingUnitAndDefaultsToRial() {
        BankSmsParser.Parsed p = BankSmsParser.parse("بانک سپه\nبرداشت: ۱۰۰٬۰۰۰٬۰۰۰\nمانده: ۷٬۶۲۹٬۰۰۶");
        assertNotNull(p);
        assertEquals("expense", p.type);
        assertEquals(100000000L, p.amountRial);
    }
    @Test public void usesTransactionAmountUnitAndIgnoresBalanceUnit() {
        BankSmsParser.Parsed p = BankSmsParser.parse("بانک ملی\nواریز ۵۰۰٬۰۰۰ ریال\nمانده ۲٬۰۰۰٬۰۰۰ تومان");
        assertNotNull(p);
        assertEquals(500000L, p.amountRial);
    }
    @Test public void parsesBluFriendlyIncomeAndExpenseNotifications() {
        BankSmsParser.Parsed in = BankSmsParser.parse("بلو\nعزیز، ۲۰۰٬۰۰۰ ریال به حساب شما نشست");
        assertNotNull(in);
        assertEquals("income", in.type);
        assertEquals(200000L, in.amountRial);
        BankSmsParser.Parsed out = BankSmsParser.parse("بلو\n۱۰۰٬۰۰۰ از حساب شما پرید");
        assertNotNull(out);
        assertEquals("expense", out.type);
        assertEquals(100000L, out.amountRial);
    }
    @Test public void doesNotTreatCardOrTrackingNumbersAsAmounts() {
        BankSmsParser.Parsed p = BankSmsParser.parse(
                "بانک تجارت\nخرید با کارت ۶۰۳۷۹۹۱۲۳۴۵۶۷۸۹۰\nمبلغ ۷۰٬۰۰۰ ریال\nپیگیری ۱۲۳۴۵۶۷۸۹۰۱۲");
        assertNotNull(p);
        assertEquals(70000L, p.amountRial);
    }

    @Test public void extractsBankAccountFingerprintAndSuffixWithoutKeepingFullNumber() {
        BankSmsParser.Parsed p = BankSmsParser.parse(
                "بانک سپه\nبرداشت: ۱۰۰٬۰۰۰٬۰۰۰ ریال\nحساب ۲۲۲۲۲۲۴۴۴۷۷۱\nمانده: ۷٬۶۲۹٬۰۰۶ ریال");
        assertNotNull(p);
        assertEquals("سپه", p.bank);
        assertNotNull(p.bankKey);
        assertEquals(32, p.bankKey.length());
        assertEquals("4771", p.bankAccountLast4);
    }
}
