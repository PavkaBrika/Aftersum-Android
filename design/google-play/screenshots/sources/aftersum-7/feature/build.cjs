const { createCanvas, loadImage, GlobalFonts } = require('@napi-rs/canvas')
const fs = require('node:fs')
const path = require('node:path')
const sharp = require('sharp')
const copy = require('./copy.json')
const locales = require('../locales.json')
const markets = require('../../../aftersum-7/markets.json')
const src = path.resolve(__dirname, '..')
const dest = path.join(src, 'result', 'feature')
const font = path.resolve(src, '../../../../..', 'app/src/main/res/font/onest_semibold.ttf')
if (!fs.existsSync(font)) throw Error('Missing Aftersum font: ' + font)
GlobalFonts.registerFromPath(font, 'AS-Onest')
GlobalFonts.registerFromPath(path.join(src, 'headline.ttf'), 'AS-Roboto')
GlobalFonts.registerFromPath('/System/Library/Fonts/STHeiti Medium.ttc', 'TCFont')
const system = {
  vi: 'AS-Roboto',
  'cs-CZ': 'AS-Roboto',
  ar: 'Geeza Pro',
  'hi-IN': 'Kohinoor Devanagari',
  'ja-JP': 'Hiragino Sans',
  'ko-KR': 'Apple SD Gothic Neo',
  'zh-TW': 'TCFont',
}
const w = 1024,
  h = 500,
  scale = 3
const crop = (ctx, img, x, y, width, rect) => {
  const [sx, sy, sw, sh, r] = rect,
    height = (sh * width) / sw
  const radius = (r * width) / sw
  const clip = () => {
    ctx.beginPath()
    ctx.roundRect(x, y, width, height, radius)
  }
  ctx.save()
  ctx.fillStyle = '#0d302a'
  ctx.shadowColor = 'rgba(1,22,17,0.43)'
  ctx.shadowBlur = 12 * scale
  ctx.shadowOffsetY = 7 * scale
  clip()
  ctx.fill()
  ctx.restore()
  ctx.save()
  clip()
  ctx.clip()
  ctx.imageSmoothingQuality = 'high'
  ctx.drawImage(img, sx, sy, sw, sh, x, y, width, height)
  ctx.restore()
}
function label(ctx, key) {
  const [a, b, c] = copy[key],
    rtl = locales[key].rtl,
    asian = ['zh-TW', 'ja-JP', 'ko-KR'].includes(key)
  const family = system[key] || 'Helvetica Neue'
  const origin = rtl ? 885 : 139
  ctx.textAlign = rtl ? 'right' : 'left'
  ctx.direction = rtl ? 'rtl' : 'ltr'
  ctx.fillStyle = '#DDF58A'
  ctx.font = '600 26px "AS-Onest"'
  ctx.fillText('Aftersum', origin, 153)
  let size, step, ma, mb
  for (size = asian ? 80 : rtl ? 82 : 73; size >= 43; size--) {
    ctx.font = '700 ' + size + 'px "' + family + '"'
    ma = ctx.measureText(a)
    mb = ctx.measureText(b)
    step = Math.max(Math.min(70, size + 6), ma.actualBoundingBoxDescent + mb.actualBoundingBoxAscent + 9)
    if (
      Math.max(ma.width, mb.width) <= 362 &&
      step + ma.actualBoundingBoxAscent + mb.actualBoundingBoxDescent <= 150
    )
      break
  }
  if (size < 43) throw Error('Title overflow in ' + key)
  const y = 247 - (step + mb.actualBoundingBoxDescent - ma.actualBoundingBoxAscent) / 2
  ctx.fillStyle = '#fff2d6'
  if (key === 'zh-TW' || key === 'hi-IN') {
    ctx.lineWidth = key === 'zh-TW' ? 2.1 : 1
    ctx.strokeStyle = ctx.fillStyle
    ctx.strokeText(a, origin, y)
    ctx.strokeText(b, origin, y + step)
  }
  ctx.fillText(a, origin, y)
  ctx.fillText(b, origin, y + step)
  ctx.fillStyle = '#E3ECDC'
  const subtitle = family === 'AS-Roboto' ? 'Helvetica Neue' : family
  let small
  for (small = asian ? 24 : rtl ? 26 : 22.5; small >= 16; small -= 0.5) {
    ctx.font = '500 ' + small + 'px "' + subtitle + '"'
    if (ctx.measureText(c).width <= 363) break
  }
  if (small < 16) throw Error('Subtitle overflow in ' + key)
  const m = ctx.measureText(c)
  ctx.fillText(c, origin, 345 + (m.actualBoundingBoxAscent - m.actualBoundingBoxDescent) / 2)
}

// Capture coordinates for the period balance, the next complete savings
// card after the photo goal, and the first collection in the overview.
// Font metrics change the height of each block for some scripts.
function cardsFor(key) {
  const [x, y, width, height, radius] = locales[key].focus[3]
  const [sx, sy, sw, , corner] = locales[key].focus[4]
  const heroHeight = { ar: 458, 'hi-IN': 396, 'zh-TW': 392, 'ja-JP': 409, 'ko-KR': 408 }[key] || 386
  const debtHeight = { ar: 183, kk: 197, 'cs-CZ': 197 }[key] || 169
  return [
    ['finance', [44, key === 'ar' ? 268 : 250, 992, heroHeight, 56], 538, 352],
    ['goals', [x, y + height + 34, width, height - 427, radius], 574, 295],
    ['dates', [sx, sy, sw, debtHeight, corner], 536, 281],
  ]
}

async function render(key, bg) {
  const rtl = locales[key].rtl
  const frame = createCanvas(w * scale, h * scale),
    ctx = frame.getContext('2d')
  ctx.scale(scale, scale)
  ctx.save()
  // Mirror only the decorative background. The app already rendered the RTL UI.
  if (rtl) {
    ctx.translate(w, 0)
    ctx.scale(-1, 1)
  }
  ctx.drawImage(bg, 0, 0, w, h)
  ctx.restore()
  label(ctx, key)
  const cards = cardsFor(key)
  const pixels = cards.reduce((n, [, rect, , width]) => n + (width * rect[3]) / rect[2], 0)
  const ratio = Math.min(1, 331 / pixels),
    gap = 13
  let y = (h - pixels * ratio - gap * 2) / 2
  for (const [asset, rect, left, width] of cards) {
    const img = await loadImage(path.join(src, 'raw', key, asset + '.png'))
    const [sx, sy, sw, sh] = rect
    const x = left + (width - width * ratio) / 2
    if (
      img.width !== 1080 ||
      img.height !== 2400 ||
      sx < 0 ||
      sy < 0 ||
      sw <= 0 ||
      sh <= 0 ||
      sx + sw > img.width ||
      sy + sh > img.height
    )
      throw Error('Invalid crop for ' + key + '/' + asset)
    if (x < 526 || x + width * ratio > 900 || y < 68 || y + (width * ratio * sh) / sw > 432)
      throw Error('Card outside content area for ' + key + '/' + asset)
    crop(ctx, img, rtl ? w - x - width * ratio : x, y, width * ratio, rect)
    y += (width * ratio * sh) / sw + gap
  }
  const target = path.join(dest, 'feature-graphic-' + key + '.png')
  const image = await sharp(frame.toBuffer('image/png'))
    .resize(w, h)
    .removeAlpha()
    .png({ compressionLevel: 8 })
    .toFile(target)
  if (image.channels !== 3 || image.width !== 1024 || image.height !== 500)
    throw Error('Invalid RGB output: ' + key)
}

async function main() {
  const all = Object.keys(markets)
  const chosen = process.argv.slice(2)
  if (
    all.length !== Object.keys(copy).length ||
    all.some((k) => !locales[k] || copy[k]?.length !== 3 || copy[k].some((t) => !t.trim()))
  )
    throw Error('Feature copy does not match markets.json')
  if (chosen.some((k) => !all.includes(k))) throw Error('Unknown market')
  fs.mkdirSync(dest, { recursive: true })
  const bg = await loadImage(path.join(__dirname, 'background.png'))
  for (const key of chosen.length ? chosen : all) {
    await render(key, bg)
    console.log(key)
  }
}
main().catch((err) => {
  console.error(err)
  process.exitCode = 1
})
