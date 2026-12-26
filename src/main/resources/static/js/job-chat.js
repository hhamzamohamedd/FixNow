document.querySelectorAll('.job-chat').forEach(chat => {
    const log = chat.querySelector('.job-chat-log');
    const status = chat.querySelector('.job-chat-status');
    const badge = chat.querySelector('.job-chat-new');
    const form = chat.querySelector('form');
    const peer = Number(chat.dataset.peer);
    const seenKey = 'fixnow.chat.' + chat.dataset.job + '.' + peer;
    const time = new Intl.DateTimeFormat(undefined, {month:'short', day:'numeric', hour:'numeric', minute:'2-digit'});
    let active = chat.dataset.open === 'true';
    let paused = false;
    let loading = false;
    let revision = 0;
    let previous = '';
    let latest = 0;
    let sendError = '';
    let seen = 0;
    try { seen = Number(localStorage.getItem(seenKey)); } catch {}

    function markSeen() {
        chat.dataset.seen = String(latest);
        if (latest) chat.dispatchEvent(new CustomEvent('chat-seen', {bubbles: true}));
        seen = latest;
        badge.hidden = true;
        try { localStorage.setItem(seenKey, String(seen)); } catch {}
    }

    function render(messages) {
        const signature = JSON.stringify(messages);
        if (signature === previous) return;
        const bottom = !previous || log.scrollHeight - log.scrollTop - log.clientHeight < 48;
        previous = signature;
        const fragment = document.createDocumentFragment();
        for (const message of messages) {
            const incoming = message.senderId === peer;
            if (incoming) latest = Math.max(latest, message.id);
            const bubble = document.createElement('div');
            bubble.className = incoming ? 'chat-incoming' : 'chat-outgoing';
            const label = document.createElement('small');
            label.textContent = (incoming ? message.senderName : 'You') + ' · ' + time.format(message.timestamp);
            const text = document.createElement('div');
            text.textContent = message.content;
            bubble.append(label, text);
            if (message.photoCount) {
                const strip = document.createElement('div');
                strip.className = 'photo-strip';
                for (let i = 0; i < message.photoCount; i++) {
                    const link = document.createElement('a');
                    link.href = chat.querySelector('.job-chat-body').dataset.photoBase + message.id + '/' + i;
                    link.target = '_blank';
                    link.rel = 'noopener';
                    const image = document.createElement('img');
                    image.alt = 'Open chat photo ' + (i + 1);
                    image.loading = 'lazy';
                    image.src = link.href;
                    link.append(image);
                    strip.append(link);
                }
                bubble.append(strip);
            }
            fragment.append(bubble);
        }
        log.replaceChildren(fragment);
        if (!messages.length) log.textContent = active ? 'Start the conversation.' : 'No messages for this job.';
        if (chat.open) {
            markSeen();
            if (bottom) log.scrollTop = log.scrollHeight;
        } else badge.hidden = latest <= seen;
    }

    async function refresh() {
        if (loading || document.hidden || (!active && !chat.open)) return;
        loading = true;
        const version = revision;
        try {
            const response = await fetch(chat.dataset.history, {cache:'no-store'});
            if (!response.ok) throw new Error();
            const messages = await response.json();
            if (version !== revision) return;
            paused = response.headers.get('X-Chat-Paused') === 'true';
            active = response.headers.get('X-Chat-Open') === 'true' || paused;
            if (form) form.hidden = !active || paused;
            status.textContent = paused ? 'Chat paused by an administrator. You can still read earlier messages.'
                : active ? sendError : 'Job completed. This conversation is read-only.';
            render(messages);
        } catch {
            status.textContent = 'Unable to load messages. Check your connection or sign in again.';
        } finally { loading = false; }
    }

    chat.addEventListener('toggle', () => {
        if (chat.open) {
            markSeen();
            log.scrollTop = log.scrollHeight;
            refresh();
        }
    });
    if (!active) return;
    const input = form.querySelector('textarea');
    const photos = form.querySelector('input[type=file]');
    const button = form.querySelector('button[type=submit]');
    input.addEventListener('keydown', event => {
        if (event.key === 'Enter' && !event.shiftKey && !event.isComposing) {
            event.preventDefault();
            if (!button.disabled) form.requestSubmit();
        }
    });
    form.addEventListener('submit', async event => {
        event.preventDefault();
        const content = input.value.trim();
        if (!active || paused || (!content && !photos.files.length) || button.disabled) return;
        button.disabled = true;
        photos.disabled = true;
        button.textContent = 'Sending…';
        input.readOnly = true;
        sendError = '';
        try {
            const body = new FormData();
            body.append('requestId', chat.dataset.job);
            body.append('receiverId', peer);
            body.append('content', content);
            for (const file of photos.files) body.append('photos', file);
            const response = await fetch(chat.dataset.send, {
                method:'POST', headers:{'X-CSRF-TOKEN':form.dataset.token}, body
            });
            if (response.status === 400 || response.status === 413) {
                sendError = (await response.json()).message;
                status.textContent = sendError;
                return;
            }
            if (!response.ok) throw new Error();
            await response.json();
            input.value = '';
            photos.value = '';
            photos.dispatchEvent(new Event('change'));
            revision++;
            previous = '';
            await refresh();
        } catch {
            sendError = 'Message not confirmed. Check the conversation before retrying.';
            status.textContent = sendError;
        } finally {
            button.disabled = false;
            photos.disabled = false;
            button.textContent = 'Send';
            input.readOnly = false;
            input.focus();
        }
    });
    refresh();
    const timer = setInterval(() => {
        if (active) refresh();
        else clearInterval(timer);
    }, 5000);
});
