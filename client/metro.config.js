const { getDefaultConfig } = require('expo/metro-config');

const config = getDefaultConfig(__dirname);

// Mascota (.riv) și runtime-ul Rive de pe web (.wasm) se împachetează ca fișiere, nu ca cod.
config.resolver.assetExts.push('riv', 'wasm');

module.exports = config;
