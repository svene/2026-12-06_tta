// PROTOTYPE (throwaway, #25): htmx 4.0.2's hx-multipart calls htmx.__HCON.parse for a JSON HX-Trigger
// or HX-Location in a part, but core exposes HCON only through the extension API. Bridge it.
(() => {
    htmx.registerExtension('hx-multipart-shim', {
        init: (api) => { htmx.__HCON ??= api.HCON; },
    });
})();
