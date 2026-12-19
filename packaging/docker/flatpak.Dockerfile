# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
# Builds the Flatpak from what packaging/linux/package.sh laid out (packaging/build-linux.sh runs it). The runtime and
# SDK the manifest names come from Flathub at build time.
FROM fedora:43
RUN dnf install -y -q flatpak flatpak-builder && dnf clean all
