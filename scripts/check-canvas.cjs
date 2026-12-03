const fs = require('node:fs');
const path = require('node:path');
const { chromium } = require(process.env.PLAYWRIGHT_PATH || 'playwright');
(async () => {
  const root = path.resolve(__dirname, '..');
  process.env.TEMP = path.join(root,'.local/tmp'); process.env.TMP=process.env.TEMP;
  const browser = await chromium.launch({headless:true,channel:'msedge'});
  const page = await browser.newPage({viewport:{width:1500,height:1000}});
  const errors=[];
  page.on('pageerror', e=>errors.push(e.message));
  await page.goto(fs.readFileSync(path.join(root,'docs/design/canvas-url.txt'),'utf8'),{waitUntil:'networkidle'});
  await page.waitForTimeout(2000);
  const content = await page.locator('body').innerText();
  const source = JSON.parse(fs.readFileSync(path.join(root,'docs/design/canvas.json'),'utf8'));
  const allFramesVisible = source.frames.every(frame=>content.includes(frame.name));
  await page.screenshot({path:path.join(root,'docs/design/canvas-render.png'),fullPage:true});
  await page.locator('button[title="预览"],button[title="Preview"]').first().click();
  await page.waitForTimeout(1200);
  await page.screenshot({path:path.join(root,'docs/design/canvas-single-page.png')});
  await page.getByText('123 456',{exact:true}).last().click();
  await page.waitForTimeout(600);
  const navigated = await page.getByText('Next  654 321',{exact:true}).last().isVisible();
  await page.screenshot({path:path.join(root,'docs/design/canvas-detail-preview.png')});
  fs.writeFileSync(path.join(root,'docs/design/canvas-render-check.json'),JSON.stringify({errors,allFramesVisible,frameCount:source.frames.length,previewNavigation:navigated,hasAuthenticator:content.includes('验证码'),hasSteam:content.includes('Steam'),locked:content.includes('正在其他标签页中编辑'),body:content.slice(0,9000)},null,2));
  console.log(JSON.stringify({errors,previewNavigation:navigated,hasSteam:content.includes('Steam'),text:content.slice(0,700)}));
  await browser.close();
})();

