// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
//
// A Vite plugin for both EPUB readers: after bundling, it lists the npm packages whose code is actually in the
// bundle (modules with rendered output, so build tools and tree-shaken packages are left out), each with its
// version, licence, website and licence file, and writes them next to the bundle as `fileName`. The app's
// Settings > Advanced > Open-source licences page shows them.
import fs from 'node:fs'
import path from 'node:path'

const LICENSE_FILE = /^(licen[cs]e|copying|notice)(\.(md|txt|markdown))?$/i

function packageDirOf(id) {
    const file = id.replace(/\\/g, '/').replace(/^\0/, '').split('?')[0]
    // the last node_modules segment: nested packages belong to themselves, not to their parent
    const match = file.match(/^(.*\/node_modules\/(?:@[^/]+\/)?[^/]+)\//)
    return match ? match[1] : null
}

function readPackage(dir) {
    let pkg
    try {
        pkg = JSON.parse(fs.readFileSync(path.join(dir, 'package.json'), 'utf8'))
    } catch {
        return null
    }
    let license = pkg.license
    if (license && typeof license === 'object') license = license.type
    if (!license && Array.isArray(pkg.licenses)) license = pkg.licenses.map(l => l.type || l).join(' OR ')
    const files = fs.readdirSync(dir).filter(f => LICENSE_FILE.test(f)).sort()
    const text = files.map(f => fs.readFileSync(path.join(dir, f), 'utf8').trim()).join('\n\n') || null
    let website = pkg.homepage || (pkg.repository && (pkg.repository.url || pkg.repository)) || null
    if (typeof website === 'string') {
        website = website.replace(/^git\+/, '').replace(/\.git$/, '').replace(/^git:\/\//, 'https://')
            .replace(/^github:/, 'https://github.com/')
        if (/^[\w.-]+\/[\w.-]+$/.test(website)) website = 'https://github.com/' + website
    }
    return { name: pkg.name, version: pkg.version, license: license || 'See licence text', website, text }
}

export function bundledLicenses(fileName) {
    return {
        name: 'komalilly-bundled-licenses',
        apply: 'build',
        generateBundle(_options, bundle) {
            const dirs = new Set()
            for (const chunk of Object.values(bundle)) {
                if (chunk.type !== 'chunk') continue
                for (const [id, info] of Object.entries(chunk.modules)) {
                    if (info.renderedLength <= 0) continue
                    const dir = packageDirOf(id)
                    if (dir) dirs.add(dir)
                }
            }
            const packages = new Map()
            for (const dir of dirs) {
                const pkg = readPackage(dir)
                if (pkg && pkg.name) packages.set(pkg.name + '@' + pkg.version, pkg)
            }
            const list = [...packages.values()].sort((a, b) => a.name.localeCompare(b.name))
            this.emitFile({ type: 'asset', fileName, source: JSON.stringify(list, null, 1) })
        },
    }
}
