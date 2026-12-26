(() => {
    const {url, login} = document.currentScript.dataset;
    const main = document.querySelector('main');
    if (!main) return;
    const panel = document.createElement('section');
    panel.className = 'warning-notice';
    panel.hidden = true;
    panel.setAttribute('aria-live', 'polite');
    main.prepend(panel);
    let latest;
    let busy = false;
    async function update() {
        if (busy || document.hidden) return;
        busy = true;
        try {
            const response = await fetch(url, {cache:'no-store'});
            if (response.status === 401) {
                location.replace(login);
                return;
            }
            if (!response.ok) return;
            const notices = await response.json();
            if (!notices.length || latest === notices[0].id) return;
            latest = notices[0].id;
            panel.replaceChildren();
            const heading = document.createElement('h2');
            heading.textContent = 'Private warning from FixNow';
            panel.append(heading);
            const earlier = document.createElement('details');
            const summary = document.createElement('summary');
            summary.textContent = 'Earlier warnings';
            earlier.append(summary);
            notices.forEach((notice, index) => {
                const date = document.createElement('small');
                date.textContent = notice.date + (notice.requestId ? ' · Request #' + notice.requestId : '');
                const message = document.createElement('p');
                message.className = 'warning-text';
                message.textContent = notice.text;
                (index ? earlier : panel).append(date, message);
            });
            if (notices.length > 1) panel.append(earlier);
            panel.hidden = false;
        } catch {
            // Keep the last notice visible until the next successful refresh.
        } finally { busy = false; }
    }
    update();
    setInterval(update, 5000);
    document.addEventListener('visibilitychange', update);
})();
