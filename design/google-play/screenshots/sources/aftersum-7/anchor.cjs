const bands = require('./runs.cjs')
const names = ['finance', 'darkGraph', 'debts', 'goals', 'dates', 'annual']
function anchor(data, name, rtl = false) {
  const band = (x) => bands(data, rtl ? 1079 - x : x, 0, 14)
  const col = (x, y) =>
    data.toString('hex', 3 * (1080 * y + (rtl ? 1079 - x : x)), 3 * (1080 * y + (rtl ? 1079 - x : x) + 1))
  const bar = (x, y1, y2, color, min) =>
    band(x).find(([a, b, c]) => c === color && a >= y1 && a < y2 && b - a > min)
  const b70 = band(70)
  const white = (y1, y2, min) => bar(70, y1, y2, 'ffffff', min)
  const votes = (x1, y1, x2, y2, allowed, s = 8) => {
    let k = 0
    for (let y = y1; y < y2; y += s) for (let x = x1; x < x2; x += s) if (allowed.includes(col(x, y))) k++
    return k
  }
  if (data.length !== 1080 * 2400 * 3 || votes(40, 98, 1020, 277, ['eeedf6'], 8) > 240) return null
  function lines(y) {
    const dividers = []
    for (let j = y + 90; j < Math.min(y + 780, 2190); j++)
      if ([270, 365, 435, 551, 687, 810].every((x) => col(x, j) === 'dfe4e7')) dividers.push(j)
    return dividers
  }
  if (name === 'finance') {
    let found = white(900, 1790, 278)
    if (
      found &&
      bar(70, 140, 505, '164837', 235) &&
      votes(80, found[0], 215, found[0] + 160, ['ffcc80']) > 38
    ) {
      const top = found[0] - 4,
        ends = lines(top)
      const h = (ends[0] ?? top + 171) - top - 3
      return [45, top, 990, h >= 116 && h < 260 ? h : 168, 50, 853]
    }
  } else if (name === 'darkGraph') {
    const found = bar(rtl ? 1009 : 70, 310, 1050, '123d30', 505)
    if (found) return [47, found[0] + 133, 986, found[1] - found[0] - 129, 47, 906]
  } else if (name === 'debts') {
    let found = white(682, 1330, 650)
    if (found && bar(70, 140, 515, '164837', 230)) {
      const top = found[0] - 6,
        ends = lines(top)
      let h = (ends[1] ?? top + 368) - top - 2
      return [45, top, 990, h > 274 && h < 536 ? h : 366, 55, 930]
    }
  } else if (name === 'goals') {
    let found = white(160, 502, 720)
    if (found && votes(175, found[0] + 90, 870, found[0] + 360, ['ffffff', 'f1f3f5', 'e7ebee']) < 300)
      return [44, found[0] - 6, 992, found[1] - found[0] + 12, 54, 876]
  } else if (name === 'dates') {
    const badge = bar(108, 330, 880, 'fff1da', 64)
    if (badge && white(225, 685, 480)) {
      const end = bar(107, badge[0] + 336, 1700, 'f1f3f5', 60)
      const d = lines(badge[0])
      const top = d.length ? Math.round(badge[0] + badge[1] - d[0] + 4) : badge[0] - 29
      const h = end ? end[0] - 29 - top : 515
      return [66, top, 950, h > 410 && h < 775 ? h : 515, 46, 814]
    }
  } else if (name === 'annual') {
    let found = white(1140, 1820, 385)
    if (found && votes(180, 600, 950, 1310, ['ef9a9a']) > 500)
      return [44, found[0] - 3, 992, found[1] - found[0] + 7, 57, 827]
  }
  return null
}
module.exports = { anchor, names }
if (require.main === module)
  (async () => {
    const sharp = require('sharp')
    for (const sub of process.argv.slice(2))
      for (const n of names) {
        const raw = await sharp(sub + '/' + n + '.png')
          .removeAlpha()
          .raw()
          .toBuffer()
        console.log(sub, n, anchor(raw, n, sub.endsWith('/ar'))?.join(' ') || 'INVALID')
      }
  })()
