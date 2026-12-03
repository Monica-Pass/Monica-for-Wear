const fs=require('node:fs'),path=require('node:path'),zlib=require('node:zlib');
const {chromium}=require(process.env.PLAYWRIGHT_PATH || 'playwright');
(async()=>{const root=path.resolve(__dirname,'..');process.env.TEMP=path.join(root,'.local/tmp');process.env.TMP=process.env.TEMP;
const browser=await chromium.launch({headless:true,channel:'msedge'});const original=JSON.parse(fs.readFileSync(path.join(root,'docs/design/canvas.json'),'utf8'));const result=[];
const ids=process.argv.slice(2);for(const id of ids.length?ids:['batch-select','batch-pricing','sale-results','otp-transfer','otp-qr','steam-info','guard-recovery','guard-resume','mafile-import','otp-manage','otp-association','steam-organize']){
 const frame=original.frames.find(f=>f.id===id);const doc={...original,frames:[frame,...original.frames.filter(f=>f.id!==id)]};
 const hash=zlib.deflateRawSync(Buffer.from(JSON.stringify(doc))).toString('base64url');const page=await browser.newPage({viewport:{width:1000,height:900}});const errors=[];page.on('pageerror',e=>errors.push(e.message));
 await page.goto('http://127.0.0.1:5186/?project=monica-wear-verify-'+id+'#docz='+hash,{waitUntil:'networkidle'});
 await page.locator('button[title="预览"],button[title="Preview"]').first().click();await page.waitForTimeout(500);
 await page.screenshot({path:path.join(root,'docs/design/canvas-'+id+'.png')});result.push({id,visible:await page.getByText(frame.name,{exact:true}).last().isVisible(),errors});await page.close();
}
fs.writeFileSync(path.join(root,ids.length?'docs/design/scoped-preview-check.json':'docs/design/feature-preview-check.json'),JSON.stringify(result,null,2));console.log(JSON.stringify(result));await browser.close();if(result.some(r=>!r.visible||r.errors.length))throw new Error('Canvas preview did not render the expected frames')})().catch(e=>{console.error(e);process.exit(1)});
