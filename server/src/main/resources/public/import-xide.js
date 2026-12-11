(() => {
    const modal = document.getElementById('xideImportModal');
    const openButton = document.getElementById('openXideImportButton');
    const form = document.getElementById('xideImportForm');
    if (!modal || !openButton || !form) return;

    const status = document.getElementById('xideImportStatus');
    const submitButton = document.getElementById('submitXideImportButton');

    function closeModal() {
        modal.classList.add('hidden');
        modal.classList.remove('flex');
    }

    openButton.addEventListener('click', () => {
        form.reset();
        status.classList.add('hidden');
        modal.classList.remove('hidden');
        modal.classList.add('flex');
    });
    document.getElementById('closeXideImportButton').addEventListener('click', closeModal);
    document.getElementById('cancelXideImportButton').addEventListener('click', closeModal);
    modal.addEventListener('click', (event) => {
        if (event.target === modal) closeModal();
    });

    form.addEventListener('submit', async (event) => {
        event.preventDefault();
        status.classList.add('hidden');
        submitButton.disabled = true;

        try {
            const response = await fetch('/competition/problems/import-xide', {
                method: 'POST',
                body: new FormData(form)
            });
            const result = await response.json();
            if (!response.ok) throw new Error(result.error || `Import failed (${response.status}).`);
            window.location.reload();
        } catch (error) {
            status.textContent = error.message || 'Could not import the .xide archive.';
            status.classList.remove('hidden');
        } finally {
            submitButton.disabled = false;
        }
    });
})();
