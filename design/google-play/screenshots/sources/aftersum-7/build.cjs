const { execFileSync } = require('node:child_process')
const fs = require('node:fs')
const path = require('node:path')
process.chdir(__dirname)
const names = Object.keys(require('./locales.json'))
const chosen = process.argv.slice(2)
const profile = chosen[0]?.startsWith('--') ? chosen.shift().slice(2) : undefined
if (profile !== undefined && !['tablet-7', 'tablet-10'].includes(profile))
  throw Error('Unknown device: ' + profile)
process.env.D = path.join(__dirname, 'result')
if (
  !profile &&
  !fs.existsSync(
    path.join(
      process.env.ANDROID_HOME || path.join(process.env.HOME, 'Library/Android/sdk'),
      'skins/pixel_8/back.webp',
    ),
  )
)
  throw Error('Укажите в ANDROID_HOME путь к Android SDK с рамкой skins/pixel_8')
for (const name of chosen.length ? chosen : names) {
  if (!names.includes(name) || !/^[a-zA-Z0-9-]+$/.test(name)) throw Error('Нет такого набора в locales.json')
  console.log(name)
  for (const file of ['render.cjs', 'preview.cjs'])
    execFileSync(process.execPath, [file, name, ...(profile ? [profile] : [])], { stdio: 'inherit' })
}
