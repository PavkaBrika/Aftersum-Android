const sharp = require('sharp'),
  fs = require('fs'),
  path = require('path')
const base = process.env.D || 'result'
sharp.cache(false)
const profile = process.argv[3]
const master = path.join(base, profile || 'series')
const expected = require('./tablet.cjs').profiles[profile] || { width: 1080, height: 1920 }
const names = require('./template.json').frames.map((a) => a.file)
async function sheet(market, width = 360, gap = 5) {
  const dir = path.join(master, market)
  const h = Math.round((width * 1920) / 1080)
  let layers = []
  for (const [i, name] of names.entries()) {
    let photo = sharp(path.join(dir, name + '.png'))
    const { width: w, height: H, channels: c } = await photo.metadata()
    if (w !== expected.width || H !== expected.height || c !== 3) throw Error(name + ' has wrong format')
    const col = require('./locales.json')[market].rtl ? 2 - (i % 3) : i % 3
    layers.push({
      input: await photo.resize(width, h).toBuffer(),
      top: Math.floor(i / 3) * (h + gap),
      left: col * (width + gap),
    })
  }
  return sharp({
    create: { width: 3 * width + 2 * gap, height: 2 * h + gap, channels: 3, background: '#d5d9d9' },
  })
    .composite(layers)
    .jpeg({ quality: 88, mozjpeg: true })
    .toFile(path.join(dir, 'gallery.jpg'))
}
if (require.main === module) sheet(process.argv[2])
