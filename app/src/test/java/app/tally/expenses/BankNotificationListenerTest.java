package app.tally.expenses;

import org.junit.Test;
import static org.junit.Assert.*;

public class BankNotificationListenerTest {
    @Test public void parsesPersianDepositAndDigits() {
        BankNotificationListener.Parsed p = BankNotificationListener.parse("واریز به حساب مبلغ ۱۲۳٬۴۵۶ ریال");
        assertNotNull(p);
        assertEquals("income", p.type);
        assertEquals(123456L, p.amount);
    }

    @Test public void parsesWithdrawalAsExpense() {
        BankNotificationListener.Parsed p = BankNotificationListener.parse("برداشت از حساب مبلغ ۲۵۰۰۰ ریال");
        assertNotNull(p);
        assertEquals("expense", p.type);
        assertEquals(25000L, p.amount);
    }

    @Test public void ignoresVerificationCodes() {
        assertNull(BankNotificationListener.parse("رمز پویا ۱۲۳۴۵۶"));
        assertNull(BankNotificationListener.parse("OTP verification code 456789"));
    }

    @Test public void ignoresMessagesWithoutTransactionDirection() {
        assertNull(BankNotificationListener.parse("موجودی حساب شما ۱۲۳۴۵۶ ریال است"));
    }
}
