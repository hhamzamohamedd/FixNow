(() => {
    const earnings = document.querySelector('#technician-earnings');
    if (!earnings) return;

    function paymentSnapshot(documentToRead) {
        const total = documentToRead.querySelector('#technician-earnings')?.textContent.trim() ?? '';
        const payouts = Array.from(documentToRead.querySelectorAll('.job-ticket .job-payment, .job-ticket .job-money dl'))
            .map(element => element.textContent.replace(/\s+/g, ' ').trim());
        return JSON.stringify([total, payouts]);
    }

    const currentSnapshot = paymentSnapshot(document);
    let checking = false;

    async function checkForPayment() {
        if (checking || document.hidden) return;
        checking = true;
        try {
            const response = await fetch(window.location.href, {
                cache: 'no-store',
                headers: { 'Accept': 'text/html' },
                signal: AbortSignal.timeout(10000)
            });
            if (!response.ok || response.redirected) return;
            const page = new DOMParser().parseFromString(await response.text(), 'text/html');
            if (paymentSnapshot(page) !== currentSnapshot) window.location.reload();
        } catch {
            // Retry on the next interval; regular page use remains available.
        } finally {
            checking = false;
        }
    }

    setInterval(checkForPayment, 5000);
    document.addEventListener('visibilitychange', checkForPayment);
    window.addEventListener('pageshow', checkForPayment);
})();
