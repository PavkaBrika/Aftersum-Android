const fs = require('fs'),
  path = require('path')
const { createCanvas, loadImage, GlobalFonts, Path2D } = require('@napi-rs/canvas')
const home = process.env.ANDROID_HOME || process.env.HOME + '/Library/Android/sdk'

const { anchor, names } = require('./anchor.cjs')
const sharp = require('sharp')
sharp.cache(false)
const captions = require('./locales.json')
const market = process.argv[2] || 'en-US',
  rtl = captions[market].rtl === true
const { profiles, detail, tablet, listDetail } = require('./tablet.cjs')
const profile = process.argv[3]
const deviceSize = profiles[profile] || { width: 1080, height: 1920 }
const page = deviceSize.width
const base = process.env.D || 'result',
  target = path.join(base, profile || 'series', market)
const current = captions[market],
  source = path.join(profile || 'raw', market)
const faceName =
  current.face ||
  {
    'ja-JP': 'Hiragino Sans',
    'ko-KR': 'Apple SD Gothic Neo',
    'zh-TW': 'TCFont',
    ar: 'Geeza Pro',
    'hi-IN': 'Kohinoor Devanagari',
  }[market] ||
  'AS-Roboto'
const asian = ['ja-JP', 'ko-KR', 'zh-TW'].includes(market)
const indic = market === 'hi-IN'
GlobalFonts.registerFromPath('/System/Library/Fonts/STHeiti Medium.ttc', 'TCFont')
GlobalFonts.registerFromPath('headline.ttf', 'AS-Roboto')
fs.mkdirSync(target, { recursive: true })
fs.mkdirSync('layout', { recursive: true })
const meta = []
const cards = require('./template.json').frames

function curve(ctx, p, c, w) {
  ctx.save()
  ctx.strokeStyle = c
  ctx.lineWidth = w
  ctx.lineJoin = 'round'
  ctx.lineCap = 'round'
  ctx.stroke(new Path2D(p))
  ctx.restore()
}
function outline(ctx, x, y, w, h, r) {
  ctx.beginPath()
  ctx.roundRect(x, y, w, h, r)
  ctx.closePath()
}
function ground(ctx, i) {
  const warm = i === 2,
    wide = i < 2
  const colors = warm
    ? ['#402a29', '#884d3e', '#392120', '#c07a61']
    : i === 5
      ? ['#102f29', '#20533e', '#0b2f28', '#539176']
      : i === 4
        ? ['#122f2b', '#1f4f3f', '#0b302a', '#4d906c']
        : ['#0d302a', '#255841', '#0b3329', '#619e60']
  let grad = ctx.createLinearGradient(0, 0, 0, 1920)
  grad.addColorStop(0, colors[0])
  grad.addColorStop(0.65, colors[1])
  grad.addColorStop(1, colors[2])
  ctx.fillStyle = grad
  ctx.fillRect(0, 0, wide ? 2160 : 1080, 1920)
  ctx.save()
  if (wide) ctx.translate(i === 1 ? -1080 : 0, 0)
  let cx = wide ? 1080 : 560
  let glow = ctx.createRadialGradient(cx, 1050, 0, cx, 1060, wide ? 1070 : 970)
  glow.addColorStop(0, colors[3] + 'f2')
  glow.addColorStop(0.55, colors[3] + '80')
  glow.addColorStop(1, colors[3] + '00')
  ctx.fillStyle = glow
  ctx.fillRect(0, 0, wide ? 2160 : 1080, 1920)
  if (wide) {
    for (const [a, b, color] of [
      [0, 1.4, '#b3ea9160'],
      [1.41, 2.45, '#eba77d43'],
      [2.46, 3.1, '#b2eeae30'],
      [3.12, 4.32, '#aae09d35'],
      [4.34, 6.27, '#b4ed9e40'],
    ]) {
      ctx.beginPath()
      ctx.lineWidth = 78
      ctx.strokeStyle = color
      ctx.arc(1080, 1160, 754, a, b)
      ctx.stroke()
    }
  }
  if (i === 2) {
    curve(ctx, 'M -44 1446 L 1090 540 M 894 545 L 1090 540 L 1060 770', '#ffc3aa58', 54)
    curve(ctx, 'M 1138 745 L 93 1584 M 98 1376 L 93 1584 L 298 1580', '#ffb0966e', 49)
  }
  if (i === 3) {
    curve(
      ctx,
      'M -55 1576 C 200 1540 273 1214 640 1068 S 930 740 930 470 Q 930 415 994 444 Q 1034 464 1061 422 L 1061 558 Q 1035 595 990 567 Q 935 540 930 594',
      '#d3f69b4a',
      47,
    )
  }
  if (i === 4) {
    ctx.save()
    ctx.translate(541, 1152)
    ctx.rotate(-0.21)
    ctx.lineWidth = 48
    ctx.strokeStyle = '#a5dfc13c'
    outline(ctx, -515, -465, 1030, 959, 150)
    ctx.stroke()
    curve(ctx, 'M -507 -206 H 511 M -362 -542 V -371 M 362 -542 V -371', '#b8e7aa42', 53)
    ctx.restore()
  }
  if (i === 5) {
    for (let j = 0; j < 6; j++) {
      ctx.fillStyle = ['#d2ffb12a', '#c5ffa337', '#ddfd8c30'][j % 3]
      outline(ctx, 34 + j * 180, 1400 - j * 180, 114, 1550, 57)
      ctx.fill()
    }
  }
  ctx.restore()
}
function headline(ctx, data, i) {
  const [a, b] = current.h[i]
  const origin = rtl ? 1003 : 77
  ctx.save()
  ctx.direction = rtl ? 'rtl' : 'ltr'
  ctx.textAlign = rtl ? 'right' : 'left'
  let size = asian ? 130 : rtl ? 148 : indic ? 134 : 141
  let m, q, by, ay
  for (; size >= 80; size--) {
    ctx.font = '700 ' + size + 'px "' + faceName + '"'
    m = ctx.measureText(a)
    q = ctx.measureText(b)
    const gap = asian ? 18 : indic || rtl ? 14 : 10
    const step = Math.max(Math.min(size, 137), m.actualBoundingBoxDescent + q.actualBoundingBoxAscent + gap)
    by = Math.min(i < 2 ? 342 : 366, 370) - q.actualBoundingBoxDescent
    ay = Math.min(198, by - step)
    by = ay + step
    if (Math.max(m.width, q.width) <= 924 && ay - m.actualBoundingBoxAscent >= 42) break
  }
  if (market === 'ru-RU') {
    ay = 198
    by = 198 + Math.min(size, 137)
  }
  if (size < 80) throw Error('Tiny title ' + market + ' ' + i)
  const line = (s, baseline, color) => {
    ctx.fillStyle = color
    if (market === 'zh-TW' || indic) {
      ctx.strokeStyle = color
      ctx.lineJoin = 'round'
      ctx.lineWidth = market === 'zh-TW' ? 2.8 : 1.5
      ctx.strokeText(s, origin, baseline)
    }
    ctx.fillText(s, origin, baseline)
  }
  line(a, ay, '#FBF5E1')
  line(b, by, i === 2 ? '#FFBAA5' : '#C9F0A4')
  ctx.restore()
  meta.push({ i, title: [a, b], size, width: Math.round(Math.max(m.width, q.width)), pop: data.pop })
}
function cast(ctx, x, y, w, h, r, blur, off, amount) {
  ctx.save()
  ctx.shadowColor = 'rgba(6,15,11,' + amount + ')'
  ctx.shadowOffsetY = off
  ctx.shadowBlur = blur
  ctx.fillStyle = '#0c1812'
  outline(ctx, x, y, w, h, r)
  ctx.fill()
  ctx.restore()
}
function phone(ctx, shot, device, glass, data) {
  const { width, angle, top, fx, fy } = data
  let k = width / 1187
  const height = 2513 * k
  ctx.save()
  ctx.translate(data.x ?? 540, top + height / 2)
  ctx.rotate((angle * Math.PI) / 180)
  ctx.save()
  ctx.scale(k, k)
  ctx.translate(-1187 / 2, -2513 / 2)
  cast(ctx, 28, 20, 1121, 2472, 170, 44, 22, 0.5)
  ctx.drawImage(device, 0, 0)
  ctx.fillStyle = data.source === 'darkGraph' ? '#101519' : '#F0F2F4'
  ctx.fillRect(49, 55, 1080, 2400)

  if (market === 'ru-RU') {
    // For the store mockup, display the clock, signal and battery only.
    // The unmodified Android capture remains the source for the screen.
    ctx.save()
    const xScale = 1065.6 / 1080,
      yScale = 2368 / 2400
    const labelX = 56.2 + 801 * xScale,
      labelWidth = 61 * xScale
    ctx.drawImage(shot, 740, 0, 61, 64, labelX, 87, labelWidth, 64 * yScale)
    ctx.beginPath()
    ctx.rect(0, 0, 1187, 2513)
    ctx.rect(labelX + 2, 87 + 6 * yScale, labelWidth - 4, 50 * yScale)
    ctx.clip('evenodd')
    ctx.drawImage(shot, 56.2, 87, 1065.6, 2368)
    ctx.restore()
  } else {
    // Draw the app viewport inside the mockup. Use the same display clock and
    // indicator widgets for all markets, from the reference Android device.
    const ratioY = 2368 / 2400
    const bar = data.source === 'darkGraph' ? darkBar : lightBar
    ctx.save()
    ctx.beginPath()
    ctx.rect(56.2, 87 + 64 * ratioY, 1065.6, 2304 * ratioY)
    ctx.clip()
    ctx.drawImage(shot, 56.2, 87, 1065.6, 2368)
    ctx.restore()
    ctx.save()
    ctx.beginPath()
    ctx.rect(56.2, 87, 1065.6, 65 * ratioY)
    ctx.clip()
    ctx.drawImage(bar, 56.2, 87, 1065.6, 2368)
    ctx.restore()
  }
  ctx.drawImage(glass, 49, 55)
  ctx.restore()
  const [sx, sy, sw, sh, r, w] = data.pop,
    h = (w * sh) / sw
  const px = (sx + sw / 2 + 49 - 1187 / 2) * k + fx - w / 2
  const py = (((sy + sh / 2) * 2368) / 2400 + 87 - 2513 / 2) * k + fy - h / 2
  accent(ctx, shot, data.pop, px, py)
  ctx.restore()
}
function accent(ctx, shot, pop, px, py) {
  const [sx, sy, sw, sh, r, w] = pop
  const h = (w * sh) / sw,
    R = (w * r) / sw
  ctx.save()
  cast(ctx, px + 2, py + 4, w - 4, h - 7, R, 41, 21, 0.46)
  cast(ctx, px + 1, py + 3, w - 2, h - 5, R, 12, 8, 0.18)
  outline(ctx, px, py, w, h, R)
  ctx.clip()
  ctx.drawImage(shot, sx, sy, sw, sh, px, py, w, h)
  ctx.restore()
  ctx.lineWidth = 2.2
  ctx.strokeStyle = 'rgba(255,255,255,0.20)'
  outline(ctx, px + 1, py + 1, w - 2, h - 2, R)
  ctx.stroke()
}
const rgb = async (c, f) =>
  sharp(c.toBuffer('image/png'))
    .removeAlpha()
    .png({ compressionLevel: 7 })
    .toFile(path.join(target, f + '.png'))
function layout(w, h = 1920) {
  const c = createCanvas(w, h),
    ctx = c.getContext('2d')
  ctx.imageSmoothingEnabled = true
  ctx.imageSmoothingQuality = 'high'
  return { c, ctx }
}
function poster(count = 1) {
  const frame = layout(count * page, deviceSize.height)
  if (profile) frame.ctx.scale(page / 1080, page / 1080)
  return frame
}
let lightBar, darkBar
async function barFrom(name) {
  const s = await loadImage('reference/' + name + '.png')
  const { c, ctx } = layout(1080, 2400)
  ctx.drawImage(s, 0, 0, 801, 66, 0, 0, 801, 66)
  ctx.drawImage(s, 739, 0, 61, 66, 801, 0, 61, 66)
  ctx.drawImage(s, 862, 0, 218, 66, 862, 0, 218, 66)
  return c
}
;(async () => {
  const skin = home + '/skins/pixel_8/'
  let device, glass
  if (!profile) {
    ;[device, glass] = await Promise.all(['back', 'mask'].map((f) => loadImage(skin + f + '.webp')))
    ;[lightBar, darkBar] = await Promise.all(['finance', 'darkGraph'].map(barFrom))
  }
  if (process.env.BANK_FRAME) {
    if (profile || market !== 'ru-RU') throw Error('The bank frame needs the Russian phone capture')
    const shot = await loadImage(process.env.BANK_FRAME)
    if (shot.width !== 1080 || shot.height !== 2400) throw Error('Invalid capture size')
    const { c, ctx } = poster()
    const frame = { width: 942, top: 417, x: 560, angle: -3.5, fx: -25, fy: 76,
      pop: [43, 864, 994, 569, 50, 990] }
    current.h[3] = ['Расходы из', 'разных банков']
    ground(ctx, 3)
    phone(ctx, shot, device, glass, frame)
    headline(ctx, frame, 3)
    await rgb(c, '01b-banks')
    return
  }
  async function read(i) {
    const file = path.join(source, (profile ? cards[i].file : cards[i].source) + '.png')
    if (profile) {
      const shot = await loadImage(file)
      const pop = detail(profile, market, i)
      const panel = await listDetail(file, shot, pop, i, profile)
      return { d: { ...cards[i], pop, panel }, shot }
    }
    const raw = await sharp(file).removeAlpha().raw().toBuffer()
    const pop = current.focus?.[i] || anchor(raw, names[i], rtl)
    if (!pop) throw Error('Screen check failed: ' + file)
    const d = { ...cards[i], pop }
    const shot = await loadImage(file)
    return { d, shot }
  }
  async function paint(ctx, i) {
    const { d, shot } = await read(i)
    if (profile) {
      tablet(ctx, shot, d, i, rtl, profile, { outline, cast, accent })
    } else {
      if (rtl && i === 0) Object.assign(d, { x: 2160 - d.x, angle: -d.angle, fx: 26 - d.fx })
      if (rtl && i === 1) Object.assign(d, { x: 2160 - d.x, fx: -d.fx })
      if (d.topOfFocus !== undefined) {
        const [sx, sy, sw, sh, r, w] = d.pop
        const cy = d.top + ((((sy + sh / 2) * 2368) / 2400 + 87) * d.width) / 1187
        Object.assign(d, { fy: d.topOfFocus + (w * sh) / sw / 2 - cy })
      }
      Object.assign(d, current.device?.[i] || {})
      phone(ctx, shot, device, glass, d)
    }
    ctx.save()
    if (i === (rtl ? 0 : 1)) ctx.translate(1080, 0)
    headline(ctx, d, i)
    ctx.restore()
  }
  {
    const { c, ctx } = poster(2)
    ground(ctx, 0)
    await paint(ctx, 0)
    await paint(ctx, 1)
    const merged = c.toBuffer('image/png')
    const pane = await sharp(merged).removeAlpha().raw().toBuffer()
    for (let i = 0; i < 2; i++) {
      const offset = rtl ? 1 - i : i
      const file = path.join(target, cards[i].file + '.png')
      await sharp(merged)
        .removeAlpha()
        .extract({ top: 0, left: offset * page, width: page, height: deviceSize.height })
        .png({ compressionLevel: market === 'ru-RU' ? 8 : 6 })
        .toFile(file)
      const single = await sharp(file).raw().toBuffer()
      const stride = page * 3
      for (let y = 0; y < deviceSize.height; y++) {
        const a = (y * 2 + offset) * stride
        if (!pane.subarray(a, a + stride).equals(single.subarray(y * stride, (y + 1) * stride)))
          throw Error('bad split')
      }
    }
  }
  for (let i = 2; i < 6; i++) {
    let { c, ctx } = poster()
    ground(ctx, i)
    await paint(ctx, i)
    await rgb(c, cards[i].file)
  }
  fs.writeFileSync(
    'layout/' + (profile ? profile + '-' : '') + market + '.json',
    JSON.stringify(meta, null, 2),
  )
})()
