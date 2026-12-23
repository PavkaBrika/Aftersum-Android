const sharp = require('sharp'),
  path = require('path')
function bands(data, x, wide = 0, minLength = 28) {
  const runs = []
  let key = '',
    a = 0
  for (let y = 0; y <= 2400; y++) {
    const k = (y * 1080 + x) * 3
    const color = data.toString('hex', k, k + 3)
    if (color !== key) {
      if (y - a >= minLength) runs.push([a, y, key])
      a = y
      key = color
    }
  }
  return runs
}
module.exports = bands
if (require.main === module)
  (async () => {
    for (const name of process.argv.slice(2)) {
      const raw = await sharp(name).removeAlpha().raw().toBuffer()
      console.log(path.basename(name))
      for (let x of [70, 107, 245])
        console.log(
          x,
          bands(raw, x)
            .map(([a, b, key]) => a + '-' + b + ' ' + key)
            .join(', '),
        )
    }
  })()
