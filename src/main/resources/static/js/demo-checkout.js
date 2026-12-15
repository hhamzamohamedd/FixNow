(() => {
    const number = document.querySelector('#demo-number');
    if (!number) return;
    const samples = Array.from(document.querySelectorAll('button[data-card]'));
    function preview() {
        const digits = number.value.replaceAll(' ', '');
        const selected = samples.find(button => button.dataset.number.replaceAll(' ', '') === digits);
        document.querySelector('#sample-card').value = selected?.dataset.card || '';
        document.querySelector('#brand').textContent = selected?.dataset.brand || 'DEMO';
        document.querySelector('#digits').textContent = selected?.dataset.number || '•••• •••• •••• ••••';
        number.setCustomValidity(selected ? '' : 'Choose a demo card above. Never enter a real card.');
    }
    number.addEventListener('input', preview);
    for (const button of samples) {
        button.addEventListener('click', () => {
            number.value = button.dataset.number;
            document.querySelector('#demo-expiry').value = '12/35';
            document.querySelector('#demo-code').value = '123';
            preview();
        });
    }
})();
