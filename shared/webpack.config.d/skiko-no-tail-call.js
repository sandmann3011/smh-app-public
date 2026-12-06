// Safari 27.2: Skiko-Hüllen ohne Endaufruf (siehe shared/webpack/skiko-no-tail-call.cjs).
// Diese Datei wird in build/wasm/packages/smhweb/webpack.config.js eingefügt.
;(function () {
    const pfad = require('path');
    const loader = pfad.resolve(__dirname, '../../../../shared/webpack/skiko-no-tail-call.cjs');
    const { finden } = require(loader);
    config.module = config.module || {};
    config.module.rules = config.module.rules || [];
    config.module.rules.push({ test: /skiko\.mjs$/, use: [{ loader }] });

    // Nach dem Verkleinern prüfen, dass keine Hülle wieder zum Endaufruf wurde
    config.plugins = config.plugins || [];
    config.plugins.push({
        apply(compiler) {
            compiler.hooks.thisCompilation.tap('SkikoOhneEndaufruf', (compilation) => {
                const stufe = compiler.webpack.Compilation.PROCESS_ASSETS_STAGE_ANALYSE;
                compilation.hooks.processAssets.tap({ name: 'SkikoOhneEndaufruf', stage: stufe }, (assets) => {
                    for (const name of Object.keys(assets)) {
                        if (!/\.m?js$/.test(name)) continue;
                        const n = finden(assets[name].source().toString());
                        if (n > 0) compilation.errors.push(new Error(
                            'skiko-no-tail-call: ' + n + ' Endaufruf-Hüllen in ' + name + ' (Safari 27.2 zeichnet dann nicht)'));
                    }
                });
            });
        },
    });
})();
