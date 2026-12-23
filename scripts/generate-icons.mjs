import fs from 'node:fs';
import path from 'node:path';
import sharp from 'sharp';

const root = process.cwd();
const sourceSvg = path.join(root, 'public', 'icon.svg');
const outDir = path.join(root, 'public', 'icons');

if (!fs.existsSync(sourceSvg)) {
  console.error(`Source SVG not found: ${sourceSvg}`);
  process.exit(1);
}

fs.mkdirSync(outDir, { recursive: true });

const svgBuffer = fs.readFileSync(sourceSvg);

const standardSizes = [72, 96, 128, 144, 152, 192, 384, 512];

async function run() {
  for (const size of standardSizes) {
    const dest = path.join(outDir, `icon-${size}.png`);
    await sharp(svgBuffer, { density: 300 })
      .resize(size, size, { fit: 'contain', background: { r: 3, g: 5, b: 12, alpha: 0 } })
      .png()
      .toFile(dest);
    console.log(`Generated ${path.relative(root, dest)}`);
  }

  // Maskable 512x512 icon with 20% safe padding on dark background
  const maskableInner = await sharp(svgBuffer, { density: 300 })
    .resize(360, 360, { fit: 'contain', background: { r: 3, g: 5, b: 12, alpha: 0 } })
    .png()
    .toBuffer();

  const maskableDest = path.join(outDir, 'icon-512-maskable.png');
  await sharp({
    create: {
      width: 512,
      height: 512,
      channels: 4,
      background: { r: 3, g: 5, b: 12, alpha: 1 }
    }
  })
    .composite([{ input: maskableInner, gravity: 'center' }])
    .png()
    .toFile(maskableDest);
  console.log(`Generated ${path.relative(root, maskableDest)}`);

  // Apple touch icon (180x180)
  const appleDest = path.join(outDir, 'apple-touch-icon.png');
  await sharp(svgBuffer, { density: 300 })
    .resize(180, 180, { fit: 'contain', background: { r: 3, g: 5, b: 12, alpha: 1 } })
    .flatten({ background: { r: 3, g: 5, b: 12 } })
    .png()
    .toFile(appleDest);
  console.log(`Generated ${path.relative(root, appleDest)}`);

  console.log('All PWA and Android icons generated successfully.');
}

run().catch((err) => {
  console.error('Icon generation failed:', err);
  process.exit(1);
});
