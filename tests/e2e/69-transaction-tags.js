// Transaction hashtags are validated, persisted, searchable and survive backup migration.
const { chromium, appUrl, launchOptions } = require("./harness");
let fails = 0;
const ok = (c, m) => { console.log((c ? "PASS " : "FAIL ") + m); if (!c) fails++; };
(async () => {
  const browser = await chromium.launch(launchOptions);
  const ctx = await browser.newContext({ viewport:{width:393,height:852}, locale:"fa-IR" });
  const page = await ctx.newPage(), errors=[];
  page.on("pageerror", e => errors.push(e.message));
  await page.goto(appUrl);
  await page.evaluate(() => {
    S.settings.cur="USD";
    S.accounts=[{id:"bank",name:"حساب اصلی",type:"bank",currency:"USD",opening:5000,archived:false}];
    save(); render();
  });
  await page.click('[data-act="add-out"]');
  await page.fill("#f-amt","25");
  const cat = await page.locator('#f-catgrid [data-act="f-cat"]').first().getAttribute("data-v");
  await page.click('#f-catgrid [data-act="f-cat"][data-v="'+cat+'"]');
  ok(await page.locator("#f-tags").isVisible(),"transaction form offers a hashtag field");
  await page.fill("#f-tags","#خانه #سفر #خانه #bad/tag");
  await page.click('[data-act="tx-save"]');
  const result=await page.evaluate(() => ({
    tags:S.txns[0].tags,
    searchable:srTexts(S.txns[0]).includes("#خانه"),
    migrated:migrate(JSON.parse(JSON.stringify(S))).txns[0].tags,
  }));
  ok(result.tags.join(",")==="خانه,سفر","hashtags are deduplicated and invalid punctuation is rejected: "+JSON.stringify(result.tags));
  ok(result.searchable,"history search indexes hashtags");
  ok(result.migrated.join(",")==="خانه,سفر","hashtags survive backup migration");
  await page.evaluate(() => txSheet(S.txns[0].id,"expense"));
  ok((await page.inputValue("#f-tags"))==="#خانه #سفر","editing a transaction restores its hashtags");
  ok(errors.length===0,"no browser errors: "+JSON.stringify(errors));
  await ctx.close(); await browser.close();
  console.log(fails ? fails+" FAILED" : "ALL PASSED"); process.exitCode=fails?1:0;
})().catch(e=>{console.error(e);process.exit(1);});
