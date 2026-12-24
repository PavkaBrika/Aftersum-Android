const { createCanvas } = require('@napi-rs/canvas')
const sharp = require('sharp')
const focus = require('./tablet-focus.json')

// Layout units match the 1080 × 1920 phone master. The canvas is rendered at
// the native resolution for each tablet, including the two-page panorama.
const profiles = {
  'tablet-7': { width: 1224, height: 2176, rim: 29, cap: 33, radius: 50 },
  'tablet-10': { width: 1440, height: 2560, rim: 32, cap: 32, radius: 44 },
}
const zoomWidth = [948, 920, 954, 932, 906, 952]

function detail(profile, market, i) {
  const cfg = profiles[profile]
  const rect = focus[profile]?.[market]?.[i]
  if (!rect) throw Error('Missing tablet crop: ' + [profile, market, i].join('/'))
  const [x, y, w, h, r] = rect
  if (
    x < 0 ||
    y < 0 ||
    w <= 0 ||
    h <= 0 ||
    x + w > cfg.width ||
    y + h > cfg.height ||
    !(r > 0 && r * 2 <= Math.min(w, h))
  )
    throw Error('Bad tablet crop: ' + [profile, market, i].join('/'))
  return [...rect, zoomWidth[i]]
}

// Only the floating copy of a list may omit blank space. For every row in
// the crop the pixels at either side of the cut must be identical. All
// labels, amounts, separators and icons keep their exact native pixels.
async function listDetail(file, shot, pop, i, profile) {
  const target = [728, 0, 790, 0, 0, 772][i]
  if (!target) return
  const [left, top, width, height, radius, out] = pop
  const rgb = await sharp(file).extract({ left, top, width, height }).removeAlpha().raw().toBuffer()
  let start = 0,
    best = 0,
    run = 0
  for (let x = 1; x < width; x++) {
    for (let y = 0; y < height; y++) {
      const p = (y * width + x) * 3
      if (rgb.readUIntBE(p, 3) !== rgb.readUIntBE(p - 3, 3)) {
        start = x
        break
      }
    }
    if (x - start > run) {
      best = start
      run = x - start
    }
  }
  const limit = Math.round(target * (profile === 'tablet-7' ? 1 : 0.875))
  const omit = Math.min(width - limit, run - 80)
  if (omit <= 0) return
  const split = best + Math.floor((run - omit) / 2)
  const end = split + omit
  const panel = createCanvas(width - omit, height)
  const ctx = panel.getContext('2d')
  ctx.drawImage(shot, left, top, split, height, 0, 0, split, height)
  ctx.drawImage(shot, left + end, top, width - end, height, split, 0, width - end, height)
  return { image: panel, pop: [0, 0, width - omit, height, radius, out] }
}

function tablet(ctx, shot, data, i, rtl, profile, draw) {
  const { outline, cast, accent } = draw
  const { width, height, rim, cap, radius } = profiles[profile]
  if (shot.width !== width || shot.height !== height)
    throw Error('Unexpected capture dimensions for ' + profile)
  const cover = i === 0
  const w = cover ? 786 : 808
  const screen = w - 2 * rim
  const k = screen / width
  const h = height * k + 2 * cap
  const angle = cover ? ((rtl ? 12 : -12) * Math.PI) / 180 : 0
  const cx = cover ? (rtl ? 1500 : 660) : i === 1 ? (rtl ? 499 : 1661) : 540
  const cy = cover ? 1134 : 1132
  ctx.save()
  ctx.translate(cx, cy)
  ctx.rotate(angle)
  const x = -w / 2,
    y = -h / 2

  // The bezel surrounds the complete Android display at its original ratio.
  cast(ctx, x + 1, y + 1, w - 2, h - 2, radius, 46, 25, 0.48)
  cast(ctx, x + 1, y + 1, w - 2, h - 2, radius, 14, 9, 0.36)
  const metal = ctx.createLinearGradient(x, y, -x, -y)
  for (const [stop, color] of [
    [0, '#a5aea9'],
    [0.06, '#565e60'],
    [0.23, '#293234'],
    [0.36, '#8e9997'],
    [0.55, '#414b4d'],
    [0.88, '#1e2729'],
    [1, '#667575'],
  ])
    metal.addColorStop(stop, color)
  function shell(inset, color) {
    ctx.fillStyle = color
    outline(ctx, x + inset, y + inset, w - 2 * inset, h - 2 * inset, radius - inset)
    ctx.fill()
  }
  ctx.fillStyle = metal
  for (const [offset, len] of [
    [138, 56],
    [229, 100],
  ]) {
    outline(ctx, w / 2 - 2, y + offset, 5, len, 2.5)
    ctx.fill()
  }
  shell(0, metal)
  shell(3, '#1a2023')
  shell(5, '#383e3f')
  const glass = ctx.createLinearGradient(x, y, -x, 0)
  glass.addColorStop(0, '#202426')
  glass.addColorStop(0.34, '#111417')
  glass.addColorStop(0.75, '#0a0c0e')
  glass.addColorStop(1, '#141819')
  shell(6, glass)
  const camera = profile === 'tablet-7' ? [0, y + cap / 2 + 1] : [-x - rim / 2 - 1, 0]
  for (const [rad, color] of [
    [6, '#343a3e'],
    [5.3, '#06090e'],
    [2.6, '#11223d'],
    [1.2, '#354a57'],
  ]) {
    ctx.fillStyle = color
    ctx.beginPath()
    ctx.arc(...camera, rad, 0, 2 * Math.PI)
    ctx.fill()
  }
  ctx.save()
  outline(ctx, x + rim, y + cap, screen, height * k, profile === 'tablet-7' ? 22 : 16)
  ctx.clip()
  ctx.drawImage(shot, x + rim, y + cap, screen, height * k)
  ctx.restore()

  const content = data.panel?.pop || data.pop
  const [, , sw, sh, , pw] = content
  const sy = data.pop[1]
  const ph = (pw * sh) / sw
  let center = y + cap + (sy + sh / 2) * k
  // Leave the page title visible above the photo and the three repayment rows.
  if (i >= 2) center = y + cap + sy * k + ph / 2 - (i === 2 ? 10 : 0)
  const targetX = cover ? (rtl ? 1620 : 540) : i === 1 ? (rtl ? 518 : 1642) : 540
  const left = (targetX - cx + Math.sin(angle) * center) / Math.cos(angle) - pw / 2
  const top = center - ph / 2
  const halfW = (Math.cos(angle) * pw + Math.abs(Math.sin(angle)) * ph) / 2
  const halfH = (Math.cos(angle) * ph + Math.abs(Math.sin(angle)) * pw) / 2
  const targetY = cy + Math.cos(angle) * center + Math.sin(angle) * (left + pw / 2)
  const pageX = targetX % 1080
  if (pageX - halfW < 24 || pageX + halfW > 1056 || targetY - halfH < 390 || targetY + halfH > 1840)
    throw Error('Floating detail outside safe area: ' + [profile, i, targetX, targetY])
  accent(ctx, data.panel?.image || shot, content, left, top)
  ctx.restore()
}
module.exports = { profiles, detail, tablet, listDetail }
