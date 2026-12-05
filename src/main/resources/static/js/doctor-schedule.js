import { api } from './api.js';

const form = document.querySelector('[data-slot-form]');
const list = document.querySelector('[data-schedule-list]');
const alertBox = document.querySelector('[data-schedule-alert]');

if (form && list) {
    const dateInput = form.elements.date;
    const startInput = form.elements.startTime;
    const endInput = form.elements.endTime;

    const tomorrow = new Date();
    tomorrow.setDate(tomorrow.getDate() + 1);
    dateInput.value = toIsoDate(tomorrow);
    startInput.value = '09:00';
    endInput.value = '12:00';

    form.addEventListener('submit', async (event) => {
        event.preventDefault();
        clearAlert();
        const submit = form.querySelector('[type="submit"]');
        submit.disabled = true;
        try {
            const result = await api('/api/doctor/slots', {
                method: 'POST',
                body: JSON.stringify({
                    date: dateInput.value,
                    startTime: startInput.value,
                    endTime: endInput.value,
                    slotMinutes: Number(form.elements.slotMinutes.value),
                }),
            });
            showAlert(
                `Готово: создано ${result.created}, пропущено ${result.skipped}.`,
                false,
            );
            await loadSchedule();
        } catch (error) {
            showAlert(error.message || 'Не удалось создать слоты.', true);
        } finally {
            submit.disabled = false;
        }
    });

    list.addEventListener('click', async (event) => {
        const button = event.target.closest('[data-delete-slot]');
        if (!button) {
            return;
        }
        if (!window.confirm('Удалить этот свободный слот?')) {
            return;
        }
        button.disabled = true;
        try {
            await api(`/api/doctor/slots/${button.dataset.deleteSlot}`, { method: 'DELETE' });
            await loadSchedule();
        } catch (error) {
            showAlert(error.message || 'Не удалось удалить слот.', true);
            button.disabled = false;
        }
    });

    loadSchedule();

    async function loadSchedule() {
        list.replaceChildren(createMessage('Загружаем расписание…'));
        try {
            const from = new Date();
            const to = new Date();
            to.setDate(to.getDate() + 14);
            const slots = await api(
                `/api/doctor/schedule?from=${toIsoDate(from)}&to=${toIsoDate(to)}`,
            );
            renderSlots(slots);
        } catch (error) {
            console.error(error);
            list.replaceChildren(createMessage(error.message || 'Не удалось загрузить расписание.', true));
        }
    }

    function renderSlots(slots) {
        list.replaceChildren();
        if (!slots.length) {
            list.append(createMessage('На ближайшие две недели слотов пока нет.'));
            return;
        }

        for (const slot of slots) {
            const row = document.createElement('div');
            row.className = 'schedule-item';

            const time = document.createElement('div');
            time.className = 'schedule-time';
            const date = document.createElement('strong');
            date.textContent = formatDate(slot.startsAt.slice(0, 10));
            const hours = document.createElement('span');
            hours.textContent = `${slot.startsAt.slice(11, 16)}–${slot.endsAt.slice(11, 16)}`;
            time.append(date, hours);

            const status = document.createElement('span');
            status.className = slot.available ? 'badge badge-success' : 'badge badge-muted';
            status.textContent = slot.available ? 'Свободен' : 'Занят';

            const actions = document.createElement('div');
            actions.className = 'schedule-actions';
            if (slot.available) {
                const deleteButton = document.createElement('button');
                deleteButton.type = 'button';
                deleteButton.className = 'btn btn-ghost btn-small';
                deleteButton.textContent = 'Удалить';
                deleteButton.dataset.deleteSlot = slot.id;
                actions.append(deleteButton);
            }

            row.append(time, status, actions);
            list.append(row);
        }
    }

    function showAlert(message, isError) {
        alertBox.textContent = message;
        alertBox.hidden = false;
        alertBox.classList.toggle('is-success', !isError);
    }

    function clearAlert() {
        alertBox.hidden = true;
        alertBox.textContent = '';
    }
}

function createMessage(text, isError = false) {
    const element = document.createElement('p');
    element.className = `empty-state${isError ? ' is-error' : ''}`;
    element.textContent = text;
    return element;
}

function toIsoDate(date) {
    const year = date.getFullYear();
    const month = String(date.getMonth() + 1).padStart(2, '0');
    const day = String(date.getDate()).padStart(2, '0');
    return `${year}-${month}-${day}`;
}

function formatDate(date) {
    const value = new Date(`${date}T00:00:00`);
    return new Intl.DateTimeFormat('ru-RU', {
        day: 'numeric',
        month: 'long',
        weekday: 'short',
    }).format(value);
}
