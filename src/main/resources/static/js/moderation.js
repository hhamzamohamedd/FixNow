(() => {
    const panel = document.querySelector('#moderation');
    const status = panel.querySelector('#live-status');
    let current = panel.querySelector('#live-threads');
    let busy = false;
    let previous = '';
    const editing = () => current.querySelector('dialog[open]');

    async function refresh() {
        if (busy || document.hidden) return;
        if (editing()) {
            status.textContent = 'Paused while editing';
            return;
        }
        busy = true;
        try {
            const response = await fetch(panel.dataset.source, {cache: 'no-store'});
            if (response.redirected) {
                location.reload();
                return;
            }
            if (!response.ok) throw new Error();
            const html = await response.text();
            if (editing()) return;
            // CSRF values are masked differently on every render.
            const signature = html.replace(/name="_csrf" value="[^"]*"/g, '');
            if (previous !== signature) {
                const template = document.createElement('template');
                template.innerHTML = html;
                const next = template.content.querySelector('#live-threads');
                if (!next) throw new Error();
                for (const list of current.querySelectorAll('.live-messages')) {
                    const id = list.closest('[data-job]').dataset.job;
                    const replacement = next.querySelector('[data-job="' + id + '"] .live-messages');
                    if (replacement && list.scrollTop) replacement.dataset.position = list.scrollTop;
                }
                current.replaceWith(next);
                current = next;
                current.querySelectorAll('[data-position]').forEach(list => list.scrollTop = Number(list.dataset.position));
                previous = signature;
            }
            status.textContent = 'Live · ' + new Date().toLocaleTimeString();
        } catch {
            status.textContent = 'Update failed · retrying';
        } finally { busy = false; }
    }
    panel.querySelector('#refresh-chats').addEventListener('click', refresh);
    document.addEventListener('visibilitychange', refresh);
    refresh();
    setInterval(refresh, 5000);
})();
