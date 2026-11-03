// 官方 WASM 的封装：从 stdin 读十六进制数据，对数据做一次 QMC 变换后输出 hex。
// QMC 的加解密是同一个异或运算（自反），所以这个脚本既用来"加密"造样本，也用来对拍。
// 用法: node wasm_xor.js <loader.js 绝对路径> <ekey|-> <qmc1|qmc2> [offset] < hex
const path = process.argv[2];
const ekey = process.argv[3];
const mode = process.argv[4] || 'qmc1';
const offset = parseInt(process.argv[5] || '0', 10);
const crypto = require(path);

function readStdin() {
  return new Promise((resolve, reject) => {
    const chunks = [];
    process.stdin.on('data', (c) => chunks.push(c));
    process.stdin.on('end', () => resolve(Buffer.concat(chunks).toString().trim()));
    process.stdin.on('error', reject);
  });
}

(async () => {
  await crypto.ready;
  const hex = await readStdin();
  const buf = Buffer.from(hex, 'hex');
  const u8 = new Uint8Array(buf.buffer, buf.byteOffset, buf.byteLength);
  if (mode === 'qmc1') {
    crypto.decryptQMC1(u8, offset);
  } else {
    const q = new crypto.QMC2(ekey);
    q.decrypt(u8, offset);
    q.free();
  }
  process.stdout.write(Buffer.from(u8).toString('hex'));
})().catch((e) => {
  console.error('WASM FAILED:', e && e.message ? e.message : e);
  process.exit(1);
});
