import { api } from './api.js';

const root = document.querySelector('[data-admin-appointments]');
const alertBox = document.querySelector('[data-admin-appointments-alert]');

if (root) {
    root.addEventListener('click', async (event) => {
        const button = event.target.closest('[data-admin-cancel-appointment]');
        if (button) {
            await cancelAppointment(Number(button.dataset.adminCancelAppointment));
        }
    });
    loadAppointments();
}

async function loadAppointments() {
    root.replaceChildren(createMessage('Загружаем приёмы…'));
    try {
        const appointments = await api('/api/admin/appointments');
        renderAppointments(appointments);
    } catch (error) {
        root.replaceChildren(createMessage(error.message || 'Не удалось загрузить приёмы.', true));
    }
}

function renderAppointments(appointments) {
    root.replaceChildren();
    if (!appointments.length) {
        root.append(createMessage('Записей пока нет.'));
        return;
    }

    const table = document.createElement('table');
    table.className = 'data-table';
    table.innerHTML = `
        <thead>
        <tr>
            <th>Клиент</th>
            <th>Врач</th>
            <th>Время</th>
            <th>Статус</th>
            <th></th>
        </tr>
        </thead>
    `;
    const tbody = document.createElement('tbody');
    for (const appointment of appointments) {
        const row = document.createElement('tr');
        row.append(
            cell(appointment.clientName),
            cell(`${appointment.doctorName} · ${appointment.specialtyName}`),
            cell(`${formatDate(appointment.startsAt.slice(0, 10))}, ${appointment.startsAt.slice(11, 16)}–${appointment.endsAt.slice(11, 16)}`),
            statusCell(appointment),
        );
        const actions = document.createElement('td');
        if (appointment.status === 'BOOKED' && appointment.canCancel) {
            const button = document.createElement('button');
            button.type = 'button';
            button.className = 'btn btn-ghost btn-small';
            button.textContent = 'Отменить';
            button.dataset.adminCancelAppointment = appointment.id;
            actions.append(button);
        }
        row.append(actions);
        tbody.append(row);
    }
    table.append(tbody);
    root.append(table);
}

function cell(text) {
    const element = document.createElement('td');
    element.textContent = text;
    return element;
}

function statusCell(appointment) {
    const element = document.createElement('td');
    const badge = document.createElement('span');
    badge.className = `status-badge status-${appointment.status.toLowerCase()}`;
    badge.textContent = appointment.statusTitle;
    element.append(badge);
    return element;
}

async function cancelAppointment(id) {
    const reason = window.prompt('Причина отмены (обязательно):', '');
    if (reason === null) {
        return;
    }
    if (!reason.trim()) {
        showAlert('Укажите причину отмены.', true);
        return;
    }
    try {
        await api(`/api/admin/appointments/${id}/cancel`, {
            method: 'POST',
            body: JSON.stringify({ reason }),
        });
        showAlert('Запись отменена.', false);
        await loadAppointments();
    } catch (error) {
        showAlert(error.message || 'Не удалось отменить запись.', true);
    }
}

function showAlert(message, isError) {
    alertBox.textContent = message;
    alertBox.hidden = false;
    alertBox.classList.toggle('is-success', !isError);
}

function createMessage(text, isError = false) {
    const element = document.createElement('p');
    element.className = `empty-state${isError ? ' is-error' : ''}`;
    element.textContent = text;
    return element;
}

function formatDate(date) {
    const value = new Date(`${date}T00:00:00`);
    return new Intl.DateTimeFormat('ru-RU', {
        day: 'numeric',
        month: 'long',
    }).format(value);
}
