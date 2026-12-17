const { chromium, appUrl, launchOptions } = require("./harness");
let fails = 0;
const ok = (condition, message) => {
  console.log((condition ? "PASS " : "FAIL ") + message);
  if (!condition) fails++;
};

(async () => {
  const browser = await chromium.launch(launchOptions);
  const context = await browser.newContext({ viewport: { width: 393, height: 852 }, locale: "fa-IR" });
  const page = await context.newPage();
  const errors = [];
  page.on("pageerror", error => errors.push(error.message));
  await page.goto(appUrl);

  const result = await page.evaluate(() => {
    const makeCard = prefix => {
      const base = prefix + "123456789".slice(0, 15 - prefix.length);
      for (let n = 0; n <= 9; n++) if (bankLuhn(base + n)) return base + n;
      return "";
    };
    const makeSheba = code => {
      const body = code + "0000000000000000000";
      for (let n = 0; n <= 99; n++) {
        const candidate = "IR" + String(n).padStart(2, "0") + body;
        if (bankIsValidSheba(candidate)) return candidate;
      }
      return "";
    };
    const bluCard = makeCard("62198618");
    const samanCard = makeCard("621986");
    const bluSheba = makeSheba("056");
    const melliCard = makeCard("636214");
    const legacyMelliSheba = makeSheba("062");
    const cardFa = bluCard.replace(/\d/g, d => "۰۱۲۳۴۵۶۷۸۹"[+d]);
    const shebaFa = bluSheba.replace(/\d/g, d => "۰۱۲۳۴۵۶۷۸۹"[+d]);
    const labelled = detectLabeledBankAccount("شماره حساب: ۱۲۳۴۵۶۷۸۹۰۱۲", "mellat");
    return {
      bluCard, samanCard, bluSheba, cardFa, shebaFa, melliCard, legacyMelliSheba,
      bluByCard: bankByCard(bluCard)?.id,
      samanByCard: bankByCard(samanCard)?.id,
      melliByCard: bankByCard(melliCard)?.id,
      legacyShebaValid: bankIsValidSheba(legacyMelliSheba),
      legacyShebaBank: bankBySheba(legacyMelliSheba)?.id,
      shebaValid: bankIsValidSheba(bluSheba),
      shebaBank: bankBySheba(bluSheba)?.id,
      randomNumber: detectLabeledBankAccount("پرداخت ۱۲۳۴۵۶۷۸۹۰۱۲", "mellat"),
      labelledLast4: labelled?.last4,
      digitNormalization: bankDigits("۶۲۱۹۸۶۱۸") === "62198618",
    };
  });

  ok(result.bluByCard === "blu", "Blu is distinguished by its eight-digit card prefix");
  ok(result.samanByCard === "saman", "Saman is returned for its ordinary six-digit card prefix");
  ok(result.shebaValid && result.shebaBank === "saman", "Blu-linked Sheba identifies the underlying Saman bank, not Blu");
  ok(result.melliByCard === "melli" && result.legacyShebaValid && result.legacyShebaBank === "melli", "Melli BIN and legacy Sheba code follow Homa registry");
  const logoResults = await page.evaluate(async () => Promise.all(IRANIAN_BANKS.filter(bank => bank.logo).map(async bank => ({ id: bank.id, status: (await fetch("banks/" + bank.logo)).status }))));
  ok(logoResults.every(item => item.status === 200), "all configured offline bank logos load: " + logoResults.filter(item => item.status !== 200).map(item => item.id).join(", "));
  ok(result.randomNumber === null && result.labelledLast4 === "9012", "account numbers require an explicit account label");
  ok(result.digitNormalization, "Persian digits normalize before lookup");

  await page.evaluate(() => {
    const base = blank();
    S = migrate({ ...base, settings: { ...base.settings, cur: "IRR", lastCheck: today() } });
    commit();
    accForm(null, null, "bank");
  });
  await page.click('#sheet [data-act="f-icon"]');
  const bankChoices = await page.locator("#sheet2 .bank-icon-choice").count();
  const pickerOrder = await page.evaluate(() => {
    const bank = document.querySelector("#sheet2 .bank-icon-shortcuts");
    const icons = document.querySelector("#sheet2 #iclist");
    return !!bank && !!icons && bank.compareDocumentPosition(icons) & Node.DOCUMENT_POSITION_FOLLOWING;
  });
  ok(bankChoices > 0 && pickerOrder, "bank logos appear above ordinary icons in the account emblem picker");
  await page.click('#sheet2 [data-act="ic-bank-pick"][data-v="blu"]');
  const chosenLogo = await page.evaluate(() => ({ id: F.bankLogoId, manual: F.bankLogoManual }));
  ok(chosenLogo.id === "blu" && chosenLogo.manual, "manual bank-logo choice is retained as a user preference");
  await page.locator("#f-name").fill("حساب بلو");
  await page.locator("#f-bank-card").fill(result.bluCard);
  await page.locator("#f-bank-iban").fill(result.bluSheba);
  await page.locator("#f-bank-account").fill("123456789012");
  const preview = await page.locator("#f-bank-detected").textContent();
  ok(preview.includes("بلوبانک"), "account form previews Blu when card and parent-bank Sheba agree");

  await page.click('#sheet [data-act="acc-save"]');
  const saved = await page.evaluate(() => S.accounts[0] && ({
    bankId: S.accounts[0].bankId,
    cardLast4: S.accounts[0].bankCardLast4,
    ibanLast4: S.accounts[0].bankIbanLast4,
    accountLast4: S.accounts[0].bankAccountLast4,
    cardNumber: S.accounts[0].bankCardNumber,
    iban: S.accounts[0].bankIban,
    accountNumber: S.accounts[0].bankAccountNumber,
    json: JSON.stringify(S.accounts[0]),
  }));
  ok(saved && saved.bankId === "blu", "account stores the detected bank identifier");
  ok(saved && saved.cardLast4 === result.bluCard.slice(-4) && saved.ibanLast4 === result.bluSheba.slice(-4)
      && saved.accountLast4 === "9012", "last-four indexes remain available for compact views");
  ok(saved && saved.cardNumber === result.bluCard && saved.iban === result.bluSheba
      && saved.accountNumber === "123456789012", "complete card, Sheba and account numbers persist locally");

  await page.evaluate(id => accForm(id), await page.evaluate(() => S.accounts[0].id));
  ok((await page.locator("#f-bank-card").inputValue()) === result.bluCard
    && (await page.locator("#f-bank-iban").inputValue()) === result.bluSheba
    && (await page.locator("#f-bank-account").inputValue()) === "123456789012",
    "edit form pre-fills previously saved full bank identifiers");
  await page.locator("#f-bank-account").fill("987654321098");
  await page.click('#sheet [data-act="acc-save"]');
  const edited = await page.evaluate(() => ({
    bankId: S.accounts[0].bankId,
    cardLast4: S.accounts[0].bankCardLast4,
    ibanLast4: S.accounts[0].bankIbanLast4,
    accountLast4: S.accounts[0].bankAccountLast4,
  }));
  ok(edited.bankId === "blu" && edited.cardLast4 === result.bluCard.slice(-4)
    && edited.ibanLast4 === result.bluSheba.slice(-4) && edited.accountLast4 === "1098",
    "editing an existing account persists bank identifiers and last-four values");

  await page.evaluate(() => accOpen(S.accounts[0].id));
  const accountDetails = await page.locator("#sheet").textContent();
  ok(accountDetails.includes("بلوبانک") && accountDetails.includes(result.bluCard)
    && accountDetails.includes(result.bluSheba) && accountDetails.includes("987654321098"),
    "account details display complete bank identifiers");
  const rowLayout = await page.evaluate(() => {
    const node = document.createElement("div");
    node.innerHTML = accRow(S.accounts[0], balances());
    const row = node.firstElementChild;
    return { display: getComputedStyle(row).display, direction: getComputedStyle(row).direction,
      children: [...row.children].map(x => x.className) };
  });
  ok(rowLayout.display === "flex" && rowLayout.direction === "rtl"
    && rowLayout.children[0].includes("em") && rowLayout.children[1].includes("mid")
    && rowLayout.children[2].includes("a"),
    "account rows use a stable RTL emblem-name-balance layout");
  await page.evaluate(() => {
    window.__copied = "";
    window.__shared = "";
    window.__qrPayload = "";
    window.Android = {
      copyText: value => { window.__copied = value; },
      shareText: value => { window.__shared = value; },
      qrPngBase64: value => { window.__qrPayload = value; return "aGVsbG8="; },
    };
  });
  await page.click('#sheet [data-act="bank-copy"][data-v="card"]');
  await page.click('#sheet [data-act="bank-share"]');
  const nativeActions = await page.evaluate(() => ({ copied: window.__copied, shared: window.__shared }));
  ok(nativeActions.copied === result.bluCard && nativeActions.shared.includes(result.bluSheba),
    "copy and share actions pass complete bank identifiers to Android");
  await page.click('#sheet [data-act="bank-qr"]');
  const qr = await page.locator("#sheet2 img[alt]").count();
  const qrPayload = await page.evaluate(() => window.__qrPayload);
  ok(qr === 1 && qrPayload.includes(result.bluCard) && qrPayload.includes(result.bluSheba),
    "QR sheet generates an offline code with full bank details");

  ok(errors.length === 0, "no browser errors: " + errors.join(" | "));
  await browser.close();
  if (fails) process.exit(1);
})().catch(error => {
  console.error(error);
  process.exit(1);
});
