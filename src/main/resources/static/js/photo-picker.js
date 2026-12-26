document.querySelectorAll('.photo-picker').forEach(picker => {
    const input = picker.querySelector('input');
    const strip = picker.querySelector('.photo-strip');
    const error = picker.querySelector('.photo-error');
    function preview() {
        strip.querySelectorAll('img').forEach(img => URL.revokeObjectURL(img.src));
        strip.replaceChildren();
        const files = Array.from(input.files);
        const issue = files.length > 4 ? 'Choose at most four photos.'
            : files.some(file => file.size > 5 * 1024 * 1024) ? 'Each photo must be 5 MB or smaller.'
            : files.some(file => !['image/jpeg', 'image/png'].includes(file.type)) ? 'Use JPEG or PNG photos.' : '';
        input.setCustomValidity(issue);
        error.textContent = issue;
        if (issue) return;
        files.forEach((file, index) => {
            const item = document.createElement('div');
            const img = document.createElement('img');
            img.src = URL.createObjectURL(file);
            img.alt = 'Selected photo ' + (index + 1);
            const remove = document.createElement('button');
            remove.type = 'button';
            remove.textContent = '×';
            remove.setAttribute('aria-label', 'Remove photo ' + (index + 1));
            remove.onclick = () => {
                if (input.disabled) return;
                const remaining = new DataTransfer();
                files.forEach((photo, i) => { if (i !== index) remaining.items.add(photo); });
                input.files = remaining.files;
                preview();
            };
            item.append(img, remove);
            strip.append(item);
        });
    }
    input.addEventListener('change', preview);
});
