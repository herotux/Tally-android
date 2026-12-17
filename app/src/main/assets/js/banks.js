/*
 * banks.js — Offline Iranian bank-card, Sheba and labelled account identification.
 *
 * Bank registry data is adapted from the original Homa bank registry by Hamid Saidy.
 * The registry and Homa-authored bank artwork are separately MIT licensed.
 * Never persist full card, Sheba or account numbers.
 */
/* global module */
"use strict";

const IRANIAN_BANKS = [
  { id: "melli", name: "بانک ملی ایران", iban: "017", legacyIbans: ["062"], bins: ["603799", "636214"], logo: "melli.svg" },
  { id: "mellat", name: "بانک ملت", iban: "012", bins: ["610433", "991975"], logo: "mellat.svg" },
  { id: "tejarat", name: "بانک تجارت", iban: "018", bins: ["627353", "585983"], logo: "tejarat.svg" },
  { id: "saderat", name: "بانک صادرات ایران", iban: "019", bins: ["603769"], logo: "saderat.svg" },
  { id: "sepah", name: "بانک سپه", iban: "015", bins: ["589210", "627381", "639599", "636949", "639370"], logo: "sepah.svg" },
  { id: "refah", name: "بانک رفاه کارگران", iban: "013", bins: ["589463"], logo: "refah.svg" },
  { id: "maskan", name: "بانک مسکن", iban: "014", bins: ["628023"], logo: "maskan.svg" },
  { id: "keshavarzi", name: "بانک کشاورزی", iban: "016", bins: ["603770", "639217"], logo: "keshavarzi.svg" },
  { id: "sanat-madan", name: "بانک صنعت و معدن", iban: "011", bins: ["627961"], logo: "sanat-madan.svg" },
  { id: "post", name: "پست بانک ایران", iban: "021", bins: ["627760"], logo: "post.svg" },
  { id: "tosee-saderat", name: "بانک توسعه صادرات ایران", iban: "020", bins: ["627648", "207177"], logo: "tosee-saderat.svg" },
  { id: "tosee-taavon", name: "بانک توسعه تعاون", iban: "022", bins: ["502908"], logo: "tosee-taavon.svg" },
  { id: "tosee-credit", name: "موسسه اعتباری توسعه", iban: "051", bins: ["628157"], logo: null },
  { id: "parsian", name: "بانک پارسیان", iban: "054", bins: ["622106", "639194", "627884"], logo: "parsian.svg" },
  { id: "pasargad", name: "بانک پاسارگاد", iban: "057", bins: ["502229", "639347"], logo: "pasargad.svg" },
  { id: "karafarin", name: "بانک کارآفرین", iban: "053", bins: ["627488", "502910"], logo: "karafarin.svg" },
  { id: "saman", name: "بانک سامان", iban: "056", bins: ["621986"], logo: "saman.svg" },
  { id: "blu", name: "بلوبانک", iban: null, bins: ["62198618", "62198619"], logo: "blu.svg", parentId: "saman" },
  { id: "eghtesad-novin", name: "بانک اقتصاد نوین", iban: "055", bins: ["627412"], logo: "eghtesad-novin.svg" },
  { id: "sarmayeh", name: "بانک سرمایه", iban: "058", bins: ["639607"], logo: "sarmayeh.svg" },
  { id: "sina", name: "بانک سینا", iban: "059", bins: ["639346"], logo: "sina.svg" },
  { id: "mehr-iran", name: "بانک قرض الحسنه مهر ایران", iban: "060", bins: ["606373"], logo: "mehr-iran.svg" },
  { id: "shahr", name: "بانک شهر", iban: "061", bins: ["502806", "504706"], logo: "shahr.svg" },
  { id: "gardeshgari", name: "بانک گردشگری", iban: "064", bins: ["505416", "505426"], logo: "gardeshgari.svg" },
  { id: "dey", name: "بانک دی", iban: "066", bins: ["502938"], logo: "dey.svg" },
  { id: "iran-zamin", name: "بانک ایران زمین", iban: "069", bins: ["505785"], logo: "iran-zamin.svg" },
  { id: "resalat", name: "بانک قرض الحسنه رسالت", iban: "070", bins: ["504172"], logo: "resalat.svg" },
  { id: "melal", name: "موسسه اعتباری ملل", iban: "075", bins: ["606256"], logo: "melal.svg" },
  { id: "khavarmianeh", name: "بانک خاورمیانه", iban: "078", bins: ["585947"], logo: "khavar-mianeh.svg" },
  { id: "iran-venezuela", name: "بانک ایران و ونزوئلا", iban: "095", bins: [], logo: "iran-venezuela.svg" },
  { id: "central-bank", name: "بانک مرکزی جمهوری اسلامی ایران", iban: "010", bins: ["636795"], logo: null },
];

const BANK_BY_ID = Object.fromEntries(IRANIAN_BANKS.map(bank => [bank.id, bank]));
const CARD_BINS = IRANIAN_BANKS.flatMap(bank => bank.bins.map(prefix => ({ prefix, bank })))
  .sort((a, b) => b.prefix.length - a.prefix.length);

function bankNormalizeDigits(value) {
  return String(value == null ? "" : value).replace(/[۰-۹٠-٩]/g, ch => {
    const cp = ch.charCodeAt(0);
    return String(cp >= 0x06f0 && cp <= 0x06f9 ? cp - 0x06f0 : cp - 0x0660);
  });
}
function bankDigits(value) { return bankNormalizeDigits(value).replace(/\D/g, ""); }
function bankCompact(value) { return bankNormalizeDigits(value).replace(/[\s-]/g, "").toUpperCase(); }

function bankLuhn(value) {
  const digits = bankDigits(value);
  if (!/^\d{16}$/.test(digits) || /^0+$/.test(digits)) return false;
  let sum = 0;
  for (let i = 0; i < digits.length; i++) {
    let n = Number(digits[i]);
    if (i % 2 === 0) { n *= 2; if (n > 9) n -= 9; }
    sum += n;
  }
  return sum % 10 === 0;
}

function bankShebaRemainder(value) {
  const compact = bankCompact(value);
  if (!/^IR\d{24}$/.test(compact)) return -1;
  const rearranged = compact.slice(4) + compact.slice(0, 4);
  let remainder = 0;
  for (const ch of rearranged) {
    const numericValue = ch >= "0" && ch <= "9" ? ch.charCodeAt(0) - 48 : ch.charCodeAt(0) - 55;
    const digits = String(numericValue);
    for (const digit of digits) remainder = (remainder * 10 + Number(digit)) % 97;
  }
  return remainder;
}
function bankIsValidSheba(value) { return bankShebaRemainder(value) === 1; }

function bankByCard(value) {
  const digits = bankDigits(value);
  if (digits.length < 6) return null;
  const found = CARD_BINS.find(item => digits.startsWith(item.prefix));
  return found ? found.bank : null;
}
function bankBySheba(value) {
  const compact = bankCompact(value);
  if (!bankIsValidSheba(compact)) return null;
  const code = compact.slice(4, 7);
  return IRANIAN_BANKS.find(bank => bank.iban === code || (bank.legacyIbans || []).includes(code)) || null;
}
function detectBankFinancialNumber(value) {
  const compact = bankCompact(value);
  if (/^IR/.test(compact) || /^\d{24}$/.test(compact)) {
    const sheba = compact.startsWith("IR") ? compact : "IR" + compact;
    const valid = bankIsValidSheba(sheba);
    return { type: "sheba", normalized: sheba, valid, bank: valid ? bankBySheba(sheba) : null };
  }
  const digits = bankDigits(compact);
  if (/^\d{16}$/.test(digits)) {
    const valid = bankLuhn(digits);
    return { type: "card", normalized: digits, valid, bank: valid ? bankByCard(digits) : null };
  }
  if (/^\d{6,15}$/.test(digits)) return { type: "partial-card", normalized: digits, valid: false, bank: bankByCard(digits) };
  return null;
}

/* Account numbers have no national format. Only use an explicitly labelled field or text. */
function detectLabeledBankAccount(value, selectedBankId) {
  const text = bankNormalizeDigits(value);
  const match = /(?:شماره\s*)?حساب(?:\s*بانکی)?\s*[:：\-]?\s*([0-9]{6,20})/i.exec(text);
  if (!match) return null;
  const bank = selectedBankId ? BANK_BY_ID[selectedBankId] || null : null;
  return { type: "account", normalized: match[1], last4: match[1].slice(-4), bank };
}
function maskBankIdentifier(value) {
  const digits = bankDigits(value);
  return digits.length < 4 ? "" : "•••• " + digits.slice(-4);
}

if (typeof module !== "undefined" && module.exports) {
  module.exports = { IRANIAN_BANKS, BANK_BY_ID, bankNormalizeDigits, bankDigits, bankLuhn,
    bankIsValidSheba, bankByCard, bankBySheba, detectBankFinancialNumber,
    detectLabeledBankAccount, maskBankIdentifier };
}
if (typeof window !== "undefined") {
  Object.assign(window, { IRANIAN_BANKS, BANK_BY_ID, bankNormalizeDigits, bankDigits, bankLuhn,
    bankIsValidSheba, bankByCard, bankBySheba, detectBankFinancialNumber,
    detectLabeledBankAccount, maskBankIdentifier });
}
