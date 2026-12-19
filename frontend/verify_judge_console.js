import puppeteer from 'puppeteer-core';
import fs from 'fs';
import path from 'path';

const EDGE_PATH = 'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe';
const ARTIFACT_DIR = 'C:\\Users\\lrksi\\.gemini\\antigravity\\brain\\c8f8ce64-947a-4ae0-abe0-b7840c9bdc4c';
const LOCAL_SCREEN_DIR = 'C:\\BuildX\\frontend\\test_screens';

if (!fs.existsSync(LOCAL_SCREEN_DIR)) {
  fs.mkdirSync(LOCAL_SCREEN_DIR, { recursive: true });
}

async function clickTabByText(page, text) {
  const success = await page.evaluate((btnText) => {
    const buttons = Array.from(document.querySelectorAll('button'));
    const target = buttons.find(b => b.innerText && b.innerText.includes(btnText));
    if (target) {
      target.click();
      return true;
    }
    return false;
  }, text);
  if (!success) {
    throw new Error(`Button containing text "${text}" was not found!`);
  }
}

async function run() {
  console.log('[STAGE 1.10.5 AUDIT] Launching Edge headless via puppeteer-core...');
  const browser = await puppeteer.launch({
    executablePath: EDGE_PATH,
    headless: 'new',
    args: ['--no-sandbox', '--disable-setuid-sandbox', '--window-size=1440,900']
  });

  const page = await browser.newPage();
  await page.setViewport({ width: 1440, height: 900 });

  page.on('console', msg => {
    if (msg.type() === 'error') {
      console.log(`[PAGE ERROR] ${msg.text()}`);
    }
  });

  page.on('pageerror', error => {
    console.error(`[PAGE UNCAUGHT ERROR]`, error);
  });

  console.log('[STAGE 1.10.5 AUDIT] Navigating to http://localhost:5173 ...');
  await page.goto('http://localhost:5173', { waitUntil: 'networkidle0', timeout: 15000 });

  async function takeScreen(name) {
    const localPath = path.join(LOCAL_SCREEN_DIR, `${name}.png`);
    const artPath = path.join(ARTIFACT_DIR, `${name}.png`);
    await page.screenshot({ path: localPath, fullPage: false });
    fs.copyFileSync(localPath, artPath);
    console.log(`[SCREENSHOT] Saved: ${name}.png (${fs.statSync(localPath).size} bytes)`);
  }

  // 1. OVERVIEW TAB
  console.log('\n--- VERIFYING TAB 1: OVERVIEW ---');
  await page.waitForSelector('h1');
  const title = await page.$eval('h1', el => el.innerText);
  console.log(`Header found: "${title}"`);
  await new Promise(r => setTimeout(r, 1000));
  await takeScreen('tab1_overview');

  // 2. SIMULATION TAB
  console.log('\n--- VERIFYING TAB 2: AUTONOMOUS SIMULATION ---');
  await clickTabByText(page, '2. SIMULATION');
  await new Promise(r => setTimeout(r, 1500));
  await page.waitForSelector('canvas');
  console.log('Simulation canvas found. Checking default play state...');

  let pillText = await page.evaluate(() => {
    const pills = Array.from(document.querySelectorAll('span'));
    const p = pills.find(el => el.innerText && (el.innerText.includes('PLAYING') || el.innerText.includes('PAUSED')));
    return p ? p.innerText : 'NOT_FOUND';
  });
  console.log(`Initial Sim Pill: "${pillText}"`);
  await takeScreen('tab2_simulation_playing');

  // Test Spacebar Play/Pause Toggle
  console.log('Sending Spacebar key press to pause...');
  await page.keyboard.press('Space');
  await new Promise(r => setTimeout(r, 600));

  pillText = await page.evaluate(() => {
    const pills = Array.from(document.querySelectorAll('span'));
    const p = pills.find(el => el.innerText && (el.innerText.includes('PLAYING') || el.innerText.includes('PAUSED')));
    return p ? p.innerText : 'NOT_FOUND';
  });
  console.log(`After Spacebar Press: "${pillText}"`);
  await takeScreen('tab2_simulation_paused');

  console.log('Sending Spacebar key press to resume...');
  await page.keyboard.press('Space');
  await new Promise(r => setTimeout(r, 600));

  pillText = await page.evaluate(() => {
    const pills = Array.from(document.querySelectorAll('span'));
    const p = pills.find(el => el.innerText && (el.innerText.includes('PLAYING') || el.innerText.includes('PAUSED')));
    return p ? p.innerText : 'NOT_FOUND';
  });
  console.log(`After Second Spacebar Press: "${pillText}"`);

  // 3. LIVE MAP TAB
  console.log('\n--- VERIFYING TAB 3: LIVE MAP ---');
  await clickTabByText(page, '3. LIVE MAP');
  await new Promise(r => setTimeout(r, 1500));
  await takeScreen('tab3_live_map');

  // 4. CAMERA AI TAB
  console.log('\n--- VERIFYING TAB 4: CAMERA AI ---');
  await clickTabByText(page, '4. CAMERA AI');
  await new Promise(r => setTimeout(r, 1000));
  await takeScreen('tab4_camera_ai');

  // 5. BLE V2V (P2P) TAB
  console.log('\n--- VERIFYING TAB 5: BLE V2V (P2P) ---');
  await clickTabByText(page, '5. BLE V2V');
  await new Promise(r => setTimeout(r, 1000));
  await takeScreen('tab5_v2v_mesh');

  // 6. AHEAD WARNING TAB
  console.log('\n--- VERIFYING TAB 6: AHEAD WARNING ---');
  await clickTabByText(page, '6. AHEAD WARNING');
  await new Promise(r => setTimeout(r, 1200));
  await takeScreen('tab6_ahead_warning');

  // 7. COLLISION RISK TAB
  console.log('\n--- VERIFYING TAB 7: COLLISION RISK ---');
  await clickTabByText(page, '7. COLLISION RISK');
  await new Promise(r => setTimeout(r, 1000));
  await takeScreen('tab7_collision_risk');

  // 8. JUNCTION REPORTING TAB
  console.log('\n--- VERIFYING TAB 8: JUNCTION REPORTING ---');
  await clickTabByText(page, '8. JUNCTION REPORT');
  await new Promise(r => setTimeout(r, 1000));
  await takeScreen('tab8_junction_reporting');

  // 9. EVIDENCE MATRIX TAB
  console.log('\n--- VERIFYING TAB 9: EVIDENCE MATRIX ---');
  await clickTabByText(page, '9. EVIDENCE MATRIX');
  await new Promise(r => setTimeout(r, 1000));
  await takeScreen('tab9_evidence_matrix');

  console.log('\n[STAGE 1.10.5 AUDIT] All 9 tabs rendered and captured successfully!');
  await browser.close();
}

run().catch(err => {
  console.error('[AUDIT FATAL ERROR]', err);
  process.exit(1);
});
