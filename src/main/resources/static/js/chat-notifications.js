(() => {
    const {feed, read, token, home} = document.currentScript.dataset;
    const panel = document.createElement('aside');
    panel.className = 'chat-notices';
    panel.setAttribute('aria-label', 'New messages');
    panel.setAttribute('aria-live', 'polite');
    document.body.append(panel);
    const cards = new Map();
    const dismissed = new Set();
    const pending = new Set();
    const findChat = job => document.querySelector('.job-chat[data-job="' + job + '"]');

    function openChat(chat) {
        chat.open = true;
        chat.querySelector('summary').focus({preventScroll: true});
        chat.scrollIntoView({block: 'center'});
    }

    const target = location.hash.match(/^#chat-(\d+)$/);
    if (target && findChat(target[1])) openChat(findChat(target[1]));

    function remove(job) {
        cards.get(job)?.remove();
        cards.delete(job);
    }

    async function acknowledge(chat) {
        const {job, seen} = chat.dataset;
        if (!seen || seen === '0' || document.hidden || pending.has(seen)) return;
        pending.add(seen);
        try {
            const response = await fetch(read, {
                method: 'POST', body: new URLSearchParams({job, through: seen, _csrf: token})
            });
            if (response.status === 204 && Number(cards.get(job)?.dataset.id) <= Number(seen)) remove(job);
        } catch {
            // Unread notices are retried on the next poll.
        } finally { pending.delete(seen); }
    }
    document.addEventListener('chat-seen', event => acknowledge(event.target));

    function show(notice) {
        const job = String(notice.job);
        const chat = findChat(job);
        if (chat?.open) {
            remove(job);
            return;
        }
        if (Number(chat?.dataset.seen) >= notice.id) {
            acknowledge(chat);
            return;
        }
        if (dismissed.has(notice.id) || cards.get(job)?.dataset.id === String(notice.id)) return;
        remove(job);
        const card = document.createElement('div');
        card.dataset.id = notice.id;
        const link = document.createElement('a');
        link.href = home + (notice.status === 'COMPLETED' ? '?history=true' : '') + '#chat-' + job;
        link.onclick = event => {
            if (!chat) return;
            event.preventDefault();
            openChat(chat);
        };
        const title = document.createElement('strong');
        title.textContent = 'New message from ' + notice.senderName;
        const preview = document.createElement('span');
        preview.textContent = notice.content || 'Sent a photo';
        const action = document.createElement('small');
        action.textContent = 'Open chat · Request #' + job;
        link.append(title, preview, action);
        const close = document.createElement('button');
        close.type = 'button';
        close.setAttribute('aria-label', 'Dismiss notification');
        close.textContent = '×';
        close.onclick = () => { dismissed.add(notice.id); remove(job); };
        card.append(link, close);
        panel.prepend(card);
        cards.set(job, card);
    }

    let loading = false;
    async function poll() {
        if (document.hidden || loading) return;
        loading = true;
        try {
            const response = await fetch(feed, {cache: 'no-store', signal: AbortSignal.timeout(10000)});
            if (!response.ok || response.redirected) return;
            const notices = await response.json();
            const jobs = new Set(notices.map(item => String(item.job)));
            for (const job of cards.keys()) if (!jobs.has(job)) remove(job);
            notices.reverse().forEach(show);
        } catch {
            // A network interruption should not interrupt the current page.
        } finally { loading = false; }
    }
    window.addEventListener('pageshow', poll);
    document.addEventListener('visibilitychange', poll);
    setInterval(poll, 3000);
    poll();
})();
