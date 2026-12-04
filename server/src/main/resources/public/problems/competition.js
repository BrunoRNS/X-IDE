async function requestCloseCompetition() {
    const response = await fetch('/competition/close', {
        method: 'POST',
    });

    if (!response.ok) {
        let message = `Error: ${response.status}`;

        try {
            const payload = await response.json();
            message = payload.error || message;
        } catch (ignored) {}

        throw new Error(message);
    }

    window.location.reload();
}

export async function closeCompetition() {
    if (!confirm('Are you sure you want to end the competition?')) {
        return;
    }

    try {
        await requestCloseCompetition();
    } catch (error) {
        alert(error.message);
    }
}