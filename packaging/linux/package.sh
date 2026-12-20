#!/usr/bin/env bash
# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
# Builds the Linux app and packs it as .deb, .rpm, AppImage and .tar.gz, and lays out what flatpak-builder needs.
# Run in the repository, on Linux, with the native libraries in komelia-infra/jni/src/jvmMain/resources (GCC 14's
# libstdc++.so too, for systems with an older one) and the EPUB readers built. Needs JDK 21 (JAVA_HOME), rpmbuild, dpkg-deb and appimagetool (APPIMAGETOOL).
# The .deb and .rpm are put together here rather than by jpackage: no install scripts, which fail on systems without
# a menu folder, and dependencies that are the same on every distribution.
# Usage: package.sh <output folder>
set -euo pipefail

out=$(mkdir -p "$1" && cd "$1" && pwd)
root=$(cd "$(dirname "$0")/../.." && pwd)
here="$root/packaging/linux"
id=app.komalilly.Komalilly
license="Apache-2.0"
summary="Read comics and books from Komga or your own folders"
version=$(sed -n 's/^app-version *= *"\(.*\)"/\1/p' "$root/gradle/libs.versions.toml" | tr -d '\r')
[ -n "$version" ] || { echo "no app-version in gradle/libs.versions.toml" >&2; exit 1; }
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

"$root/gradlew" -p "$root" --no-configuration-cache :komelia-app:desktopApp:createReleaseDistributable
app="$root/komelia-app/desktopApp/build/compose/binaries/main-release/app/Komalilly"
[ -x "$app/bin/Komalilly" ] || { echo "there is no $app/bin/Komalilly" >&2; exit 1; }
icon="$root/komelia-app/desktopApp/src/main/resources/ic_launcher.png"
sed -e "s/@VERSION@/$version/" -e "s/@DATE@/$(date +%F)/" -e "s/@LICENSE@/$license/" \
  "$here/$id.metainfo.xml" > "$work/$id.metainfo.xml"

# what the .deb and the .rpm install
tree="$work/tree"
mkdir -p "$tree/opt" "$tree/usr/bin"
cp -r "$app" "$tree/opt/komalilly"
ln -s ../../opt/komalilly/bin/Komalilly "$tree/usr/bin/komalilly"
sed "s|^Exec=.*|Exec=/opt/komalilly/bin/Komalilly %F|" "$here/komalilly.desktop" > "$work/$id.desktop"
install -Dm644 "$work/$id.desktop" -t "$tree/usr/share/applications"
install -Dm644 "$icon" "$tree/usr/share/icons/hicolor/512x512/apps/$id.png"
install -Dm644 "$work/$id.metainfo.xml" -t "$tree/usr/share/metainfo"
install -Dm644 "$root/LICENSE" "$tree/usr/share/doc/komalilly/copyright"
chmod -R u+rwX,go+rX,go-w "$tree"

# WebKitGTK: the EPUB reader
mkdir "$tree/DEBIAN"
cat > "$tree/DEBIAN/control" <<CONTROL
Package: komalilly
Version: $version
Section: graphics
Priority: optional
Architecture: amd64
Maintainer: Komalilly <noreply@komalilly.app>
Installed-Size: $(du -sk --exclude=DEBIAN "$tree" | cut -f1)
Depends: libc6 (>= 2.36), libstdc++6, libgomp1, libwebkit2gtk-4.1-0, libgl1, libfontconfig1, libfreetype6, libx11-6, libxext6, libxi6, libxrender1, libxtst6, zlib1g
Description: $summary
CONTROL
dpkg-deb --root-owner-group -Zxz --build "$tree" "$out/komalilly_${version}_amd64.deb"
rm -r "$tree/DEBIAN"

# by library name, as Fedora and openSUSE name the packages differently
cat > "$work/komalilly.spec" <<SPEC
%global __os_install_post %{nil}
%global _build_id_links none
%global debug_package %{nil}
Name: komalilly
Version: $version
Release: 1
Summary: $summary
License: $license
AutoReqProv: no
Requires: libwebkit2gtk-4.1.so.0()(64bit), libgomp.so.1()(64bit), libstdc++.so.6()(64bit)
Requires: libc.so.6(GLIBC_2.36)(64bit), libGL.so.1()(64bit), libfontconfig.so.1()(64bit), libfreetype.so.6()(64bit)
Requires: libX11.so.6()(64bit), libXext.so.6()(64bit), libXi.so.6()(64bit), libXrender.so.1()(64bit)
Requires: libXtst.so.6()(64bit), libz.so.1()(64bit)
%description
Reads the comics and books on your Komga servers or in folders on this computer, and downloads from Komga to read
anywhere, even without a connection.
%install
cp -a $tree/. %{buildroot}/
%files
/opt/komalilly
/usr/bin/komalilly
/usr/share/applications/$id.desktop
/usr/share/icons/hicolor/512x512/apps/$id.png
/usr/share/metainfo/$id.metainfo.xml
/usr/share/doc/komalilly
SPEC
rpmbuild --quiet -bb --target x86_64 --define "_topdir $work/rpm" --define "_rpmdir $out" \
  --define "_rpmfilename komalilly-$version-1.x86_64.rpm" "$work/komalilly.spec"

dir="$work/Komalilly.AppDir"
mkdir "$dir" && cp -r "$app" "$dir/usr"
cp "$icon" "$dir/$id.png" && cp "$icon" "$dir/.DirIcon"
cp "$here/komalilly.desktop" "$dir/$id.desktop"
printf '#!/bin/sh\nexec "$(dirname "$(readlink -f "$0")")/usr/bin/Komalilly" "$@"\n' > "$dir/AppRun"
chmod +x "$dir/AppRun"
ARCH=x86_64 "${APPIMAGETOOL:-appimagetool}" --no-appstream "$dir" "$out/Komalilly-$version-x86_64.AppImage"

# a plain .tar.gz: unpack anywhere and run Komalilly-<version>/bin/Komalilly; nothing is installed
tgz="$work/Komalilly-$version"
cp -r "$app" "$tgz"
cp "$here/komalilly.desktop" "$tgz/$id.desktop" && cp "$icon" "$tgz/$id.png"
cp "$root/LICENSE" "$tgz/LICENSE"
cat > "$tgz/README.txt" <<README
Komalilly $version for Linux (x86_64)

Start it with bin/Komalilly in this folder; it can live anywhere and needs no installing.
For a menu entry: copy $id.desktop to ~/.local/share/applications/, change its Exec= line to
the full path of bin/Komalilly followed by %F (so comics and EPUBs open in it from the file manager),
and copy $id.png to ~/.local/share/icons/hicolor/512x512/apps/.
To remove it, delete this folder (and those two files if you made the menu entry).

The system needs glibc 2.36 or newer and the OpenGL library libGL (any desktop has it; if not: Debian and
Ubuntu: libgl1; Fedora: mesa-libGL), and for the EPUB reader WebKitGTK 4.1 (Debian and Ubuntu:
libwebkit2gtk-4.1-0; Fedora: webkit2gtk4.1).
README
chmod -R u+rwX,go+rX,go-w "$tgz"
tar -C "$work" --owner=0 --group=0 -czf "$out/Komalilly-$version-linux-x86_64.tar.gz" "Komalilly-$version"

flat="$out/flatpak"
rm -rf "$flat" && mkdir "$flat" && cp -r "$app" "$flat/Komalilly"
cp "$here/$id.yml" "$work/$id.metainfo.xml" "$flat/" && cp "$icon" "$flat/$id.png"
sed "s|^Exec=.*|Exec=komalilly %F|" "$here/komalilly.desktop" > "$flat/$id.desktop"
printf '#!/bin/sh\nexec /app/Komalilly/bin/Komalilly "$@"\n' > "$flat/komalilly.sh"
chmod +x "$flat/komalilly.sh"
ls -la "$out"
