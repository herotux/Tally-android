package app.chobkhat

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun homeScreenShowsLiveFinancialSections() {
        compose.onNodeWithText("چوب‌خط").assertIsDisplayed()
        compose.onNodeWithText("موجودی حساب‌ها").assertIsDisplayed()
        compose.onNodeWithText("درآمد این ماه").assertIsDisplayed()
        compose.onNodeWithText("هزینه این ماه").assertIsDisplayed()
        compose.onNodeWithText("حساب‌های من").assertIsDisplayed()
        compose.onNodeWithText("تراکنش‌های اخیر").assertIsDisplayed()
    }

    @Test
    fun bottomNavigationOpensTransactionsSection() {
        compose.onNodeWithText("تراکنش‌ها").performClick()
        compose.onNodeWithText("این بخش در بازنویسی بومی چوب‌خط در حال ساخت است.").assertIsDisplayed()
    }
}
