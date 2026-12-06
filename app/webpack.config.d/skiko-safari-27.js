// See app/webpack-loaders/skiko-no-tail-calls.js: keeps the website from going blank in Safari 27.2.
config.module = config.module || {};
config.module.rules = config.module.rules || [];
config.module.rules.push({
    test: /skiko\.mjs$/,
    loader: require('path').resolve(__dirname, '../../../../app/webpack-loaders/skiko-no-tail-calls.js'),
});
