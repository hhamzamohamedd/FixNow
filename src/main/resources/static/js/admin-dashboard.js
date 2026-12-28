(() => {
    const page = document.querySelector('.admin-page');
    if (!page) return;
    const panels = [...page.querySelectorAll('[data-tab]')];
    const back = page.querySelector('.admin-back');
    const key = 'fixnow-admin-view';
    let current = 'home';

    function show(name) {
        current = name;
        panels.forEach(p => p.classList.toggle('is-visible', p.dataset.tab === name));
        back.hidden = name === 'home';
    }

    // Links such as #transfers or #accounts open the screen that holds that section.
    function fromHash() {
        const name = document.getElementById(location.hash.slice(1))?.closest('[data-tab]')?.dataset.tab;
        if (name) show(name);
        return Boolean(name);
    }

    // After saving something, come back to the screen you were on.
    let saved = null;
    try {
        saved = sessionStorage.getItem(key);
        sessionStorage.removeItem(key);
    } catch (e) { /* storage blocked */ }
    document.addEventListener('submit', () => {
        try { sessionStorage.setItem(key, current); } catch (e) { /* storage blocked */ }
    }, true);

    page.classList.add('tabs-ready');
    if (!fromHash()) show(panels.some(p => p.dataset.tab === saved) ? saved : 'home');
    window.addEventListener('popstate', () => { if (!fromHash()) show('home'); });

    page.querySelectorAll('[data-open]').forEach(a => a.addEventListener('click', event => {
        event.preventDefault();
        show(a.dataset.open);
        history.pushState(null, '', a.getAttribute('href'));
        window.scrollTo(0, 0);
    }));

    page.querySelectorAll('[data-filter]').forEach(input => input.addEventListener('input', () => {
        const text = input.value.trim().toLowerCase();
        document.querySelectorAll('#' + input.dataset.filter + ' .table-wrap > table > tbody > tr').forEach(row => {
            // Ignore the text inside the edit and delete pop-ups.
            const cells = [...row.cells].map(cell => {
                const copy = cell.cloneNode(true);
                copy.querySelectorAll('dialog, button').forEach(n => n.remove());
                return copy.textContent;
            });
            row.hidden = !cells.join(' ').toLowerCase().includes(text);
        });
    }));
})();
