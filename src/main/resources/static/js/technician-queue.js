(() => {
    const offers = document.querySelector('#offers');
    if (!offers) return;
    const queue = document.querySelector('#open-requests');
    const status = document.querySelector('#queue-status');
    const cards = new Map();
    let offset = Number(queue.parentElement.dataset.time) - Date.now();

    function showOffer(ticket, key) {
        const card = document.querySelector('#offer-card').content.firstElementChild.cloneNode(true);
        const category = ticket.querySelector('h3').textContent;
        const location = ticket.querySelectorAll('.job-details dd')[1].textContent;
        const urgency = ticket.querySelector('.job-urgency').textContent;
        card.querySelector('h3').textContent = category + ' #' + ticket.dataset.id;
        card.querySelector('p').textContent = [location, urgency, 'Your net: ' + ticket.dataset.net + ' EGP'].join(' · ');
        const accept = ticket.querySelector('form').cloneNode(true);
        card.querySelector('.button-row').prepend(accept);
        card.querySelector('button[type="button"]').onclick = () => {
            try { sessionStorage.setItem(key, 'passed'); } catch {}
            card.remove();
            cards.delete(key);
            ticket.hidden = false;
            updateCount();
        };
        offers.append(card);
        cards.set(key, card);
        return card;
    }

    function updateCount() {
        queue.querySelector('.job-heading span').textContent = queue.querySelectorAll('.job-ticket:not([hidden])').length;
        document.querySelector('#available-count').textContent = queue.querySelectorAll('.job-ticket').length;
    }

    function tick() {
        const active = new Set();
        for (const ticket of queue.querySelectorAll('[data-deadline]')) {
            const seconds = Math.ceil((Number(ticket.dataset.deadline) - Date.now() - offset) / 1000);
            const key = 'offer:' + ticket.dataset.id + ':' + ticket.dataset.deadline;
            let passed = false;
            try { passed = sessionStorage.getItem(key) === 'passed'; } catch {}
            ticket.hidden = seconds > 0 && !passed;
            if (!ticket.hidden) continue;
            active.add(key);
            const card = cards.get(key) || showOffer(ticket, key);
            card.querySelector('[role=timer]').textContent = seconds + 's';
            card.querySelector('progress').value = seconds;
        }
        for (const [key, card] of cards) {
            if (!active.has(key)) {
                card.remove();
                cards.delete(key);
            }
        }
        updateCount();
    }

    function ids(column) {
        return Array.from(column.querySelectorAll('.job-ticket'), job => job.dataset.id).join(',');
    }

    let loading = false;
    async function refresh() {
        if (loading || document.hidden) return;
        loading = true;
        try {
            const response = await fetch(offers.dataset.url, {cache: 'no-store', signal: AbortSignal.timeout(10000)});
            if (!response.ok || response.redirected) throw new Error();
            const page = new DOMParser().parseFromString(await response.text(), 'text/html');
            const next = page.querySelector('#open-requests');
            if (!next) throw new Error();
            offset = Number(next.parentElement.dataset.time) - Date.now();
            if (ids(queue) !== ids(next)) {
                queue.replaceChildren(...next.children);
                cards.forEach(card => card.remove());
                cards.clear();
            }
            status.hidden = true;
            tick();
        } catch {
            status.textContent = 'Live updates paused. Retrying… Refresh the page if you need to sign in again.';
            status.hidden = false;
        } finally {
            loading = false;
        }
    }
    tick();
    setInterval(tick, 1000);
    setInterval(refresh, 3000);
    document.addEventListener('visibilitychange', refresh);
    window.addEventListener('pageshow', refresh);
})();
