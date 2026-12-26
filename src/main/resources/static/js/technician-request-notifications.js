(() => {
    if (document.querySelector('#offers')) return;

    const panel = document.createElement('aside');
    panel.className = 'request-notices';
    panel.setAttribute('aria-label', 'Incoming service requests');
    panel.setAttribute('aria-live', 'polite');
    document.body.append(panel);
    const cards = new Map();
    let loading = false;

    function render(ticket) {
        const id = ticket.dataset.id;
        if (cards.has(id)) return;
        const card = document.createElement('article');
        card.className = 'request-notice';
        const title = document.createElement('strong');
        title.textContent = 'New service request #' + id;
        const details = document.createElement('p');
        details.textContent = [
            ticket.querySelector('.job-title h3')?.textContent,
            ticket.querySelectorAll('.job-details dd')[1]?.textContent,
            ticket.querySelector('.job-urgency')?.textContent
        ].filter(Boolean).join(' · ');
        const actions = document.createElement('div');
        actions.className = 'button-row';
        const form = ticket.querySelector('form[action*="/technician/request/"]');
        if (form) actions.append(form.cloneNode(true));
        const dismiss = document.createElement('button');
        dismiss.type = 'button';
        dismiss.className = 'btn-secondary';
        dismiss.textContent = 'Dismiss';
        dismiss.onclick = () => { card.remove(); cards.delete(id); };
        actions.append(dismiss);
        card.append(title, details, actions);
        panel.prepend(card);
        cards.set(id, card);
    }

    async function refresh() {
        if (document.hidden || loading) return;
        loading = true;
        try {
            const response = await fetch('/technician/queue', {cache: 'no-store', signal: AbortSignal.timeout(10000)});
            if (!response.ok || response.redirected) return;
            const page = new DOMParser().parseFromString(await response.text(), 'text/html');
            const tickets = [...page.querySelectorAll('#open-requests .job-ticket')];
            const active = new Set(tickets.map(ticket => ticket.dataset.id));
            for (const [id, card] of cards) {
                if (!active.has(id)) { card.remove(); cards.delete(id); }
            }
            tickets.forEach(render);
        } catch {} finally { loading = false; }
    }
    window.addEventListener('pageshow', refresh);
    document.addEventListener('visibilitychange', refresh);
    setInterval(refresh, 3000);
    refresh();
})();
