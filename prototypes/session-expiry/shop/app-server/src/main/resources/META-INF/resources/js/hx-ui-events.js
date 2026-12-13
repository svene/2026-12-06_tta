// PROTOTYPE (throwaway, #39): UI events from an hx-sse channel, as an htmx 4 extension.
// <div hx-sse:connect="/ui-events" hx-ui-events></div>
// - Each named message (event: OrderChanged, data: {"id":"4711"}) fires as a UI event on body,
//   with the parsed data as its detail, so components filter on detail.id:
//   hx-trigger="OrderChanged[detail.id=='4711'] from:body". Data that is not a JSON object gives {}.
//   hx-sse's own dispatch (on the channel element, detail {data, id = the SSE id field}) is cancelled.
// - Every opening of the channel, the first included, fires ChannelOpened on body (catch-up, #24).
(() => {
    let api;
    const on = (elt) => elt && api.attributeValue(elt, "hx-ui-events") != null;

    htmx.registerExtension("ui-events", {
        init: (internalAPI) => { api = internalAPI; },

        htmx_sse_before_message: (elt, detail) => {
            if (!on(elt)) return;
            let m = detail.message;
            if (!m.event) return; // unnamed messages swap content: leave them to hx-sse
            let data = {};
            try { data = m.data ? JSON.parse(m.data) : {}; } catch { /* a bare name: no id */ }
            if (typeof data !== "object" || data === null || Array.isArray(data)) data = {};
            htmx.trigger(document.body, m.event, data);
            return false; // hx-sse skips its own dispatch
        },

        htmx_sse_after_connection: (elt) => {
            if (on(elt)) htmx.trigger(document.body, "ChannelOpened", {});
        },
    });
})();
