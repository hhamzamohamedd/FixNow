(() => {
    const main = document.querySelector('main[data-status-url]');
    if (!main) return;
    let reloading = false;
    function reloadOnce() {
        if (reloading) return;
        reloading = true;
        location.reload();
    }

    const count = main.querySelector('[data-availability-url]');
    if (count) {
        let updating = false;
        async function refreshCount() {
            if (updating || document.hidden) return;
            updating = true;
            try {
                const response = await fetch(count.dataset.availabilityUrl, {
                    cache: 'no-store', signal: AbortSignal.timeout(10000)
                });
                if (!response.ok || response.redirected) return;
                const revision = response.headers.get('X-Presence-Revision');
                if (revision && count.dataset.presenceRevision && revision !== count.dataset.presenceRevision) {
                    reloadOnce();
                    return;
                }
                const value = await response.json();
                if (Number.isInteger(value)) count.textContent = String(value);
            } catch {
                // Keep the last known count until the next successful poll.
            } finally {
                updating = false;
            }
        }
        setInterval(refreshCount, 2000);
        document.addEventListener('visibilitychange', refreshCount);
    }

    const cards = Array.from(document.querySelectorAll('[data-request-id]'));
    const statusUrl = main.dataset.statusUrl;
    if (!cards.length) return;
    let loading = false;
    async function check() {
        if (loading || document.hidden) return;
        loading = true;
        try {
            const response = await fetch(statusUrl, {cache: 'no-store', signal: AbortSignal.timeout(10000)});
            if (!response.ok || response.redirected) return;
            const current = await response.json();
            // The API includes both active requests and history. Compare only rendered requests.
            const changed = cards.some(({dataset: {requestId, requestStatus}}) =>
                Object.hasOwn(current, requestId) && current[requestId] !== requestStatus);
            if (changed) reloadOnce();
        } catch {
            // Keep the current page usable while offline; the next poll retries.
        } finally {
            loading = false;
        }
    }
    setInterval(check, 3000);
    document.addEventListener('visibilitychange', check);
    window.addEventListener('pageshow', check);
})();
