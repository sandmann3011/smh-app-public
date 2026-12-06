// Nur Entwicklung (wasmJsBrowserDevelopmentRun): Server-Aufrufe an den echten Server weiterleiten,
// damit Anmeldung und Cookies wie unter www.sags-mit-honig.de/web funktionieren.
if (config.devServer) {
    config.devServer.port = 8090;
    config.devServer.proxy = [{
        context: ["/index.php"],
        target: "https://www.sags-mit-honig.de",
        changeOrigin: true,
        secure: true,
        cookieDomainRewrite: { "*": "" },
    }];
}
