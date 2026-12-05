import { api } from './api.js';

const root = document.querySelector('[data-doctor-appointments]');
const alertBox = document.querySelector('[data-doctor-appointments-alert]');

if (root) {
    root.addEventListener('click', async (event) => {
        const completeButton = event.target.closest('[data-complete-appointment]');
        if (completeButton) {
            await completeAppointment(Number(completeButton.dataset.completeAppointment));
            return;
        }
        const cancelButton = event.target.closest('[data-doctor-cancel-appointment]');
        if (cancelButton) {
            await cancelAppointment(Number(cancelButton.dataset.doctorCancelAppointment));
        }
    });

    loadAppointments();
}

async function loadAppointments() {
    root.replaceChildren(createMessage('Загружаем приёмы…'));
    try {
        const appointments = await api('/api/doctor/appointments');
        renderAppointments(appointments);
    } catch (error) {
        root.replaceChildren(createMessage(error.message || 'Не удалось загрузить приёмы.', true));
    }
}

function renderAppointments(appointments) {
    root.replaceChildren();
    const upcoming = appointments.filter((appointment) => appointment.status === 'BOOKED');
    const history = appointments.filter((appointment) => appointment.status !== 'BOOKED').reverse();

    root.append(section('Предстоящие приёмы', upcoming, false));
    root.append(section('История', history, true));
}

function section(title, appointments, history) {
    const wrapper = document.createElement('section');
    wrapper.className = 'appointment-section';
    const heading = document.createElement('h3');
    heading.textContent = title;
    wrapper.append(heading);

    if (!appointments.length) {
        wrapper.append(createMessage(history ? 'История пока пуста.' : 'Предстоящих приёмов нет.'));
        return wrapper;
    }

    const list = document.createElement('div');
    list.className = 'appointment-list';
    for (const appointment of appointments) {
        list.append(createCard(appointment));
    }
    wrapper.append(list);
    return wrapper;
}

function createCard(appointment) {
    const card = document.createElement('article');
    card.className = 'appointment-card';

    const main = document.createElement('div');
    main.className = 'appointment-main';

    const time = document.createElement('div');
    time.className = 'appointment-time';
    const date = document.createElement('strong');
    date.textContent = formatDate(appointment.startsAt.slice(0, 10));
    const hours = document.createElement('span');
    hours.textContent = `${appointment.startsAt.slice(11, 16)}–${appointment.endsAt.slice(11, 16)}`;
    time.append(date, hours);

    const info = document.createElement('div');
    const client = document.createElement('h3');
    client.textContent = appointment.clientName;
    const specialty = document.createElement('p');
    specialty.textContent = `${appointment.specialtyName} · клиент`;
    info.append(client, specialty);

    main.append(time, info);

    const status = document.createElement('span');
    status.className = `status-badge status-${appointment.status.toLowerCase()}`;
    status.textContent = appointment.statusTitle;

    const actions = document.createElement('div');
    actions.className = 'appointment-actions';
    if (appointment.status === 'BOOKED') {
        if (appointment.canComplete) {
            const complete = document.createElement('button');
            complete.type = 'button';
            complete.className = 'btn btn-primary btn-small';
            complete.textContent = 'Завершить';
            complete.dataset.completeAppointment = appointment.id;
            actions.append(complete);
        } else {
            const note = document.createElement('span');
            note.className = 'appointment-note';
            note.textContent = 'Завершение доступно после окончания приёма';
            actions.append(note);
        }
        if (appointment.canCancel) {
            const cancel = document.createElement('button');
            cancel.type = 'button';
            cancel.className = 'btn btn-ghost btn-small';
            cancel.textContent = 'Отменить';
            cancel.dataset.doctorCancelAppointment = appointment.id;
            actions.append(cancel);
        }
    } else if (appointment.cancelReason) {
        const note = document.createElement('span');
        note.className = 'appointment-note';
        note.textContent = `Причина: ${appointment.cancelReason}`;
        actions.append(note);
    }

    card.append(main, status, actions);
    return card;
}

async function completeAppointment(id) {
    if (!window.confirm('Завершить приём?')) {
        return;
    }
    try {
        await api(`/api/doctor/appointments/${id}/complete`, { method: 'POST' });
        showAlert('Приём завершён.', false);
        await loadAppointments();
    } catch (error) {
        showAlert(error.message || 'Не удалось завершить приём.', true);
    }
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
        await api(`/api/doctor/appointments/${id}/cancel`, {
            method: 'POST',
            body: JSON.stringify({ reason }),
        });
        showAlert('Приём отменён. Слот снова свободен.', false);
        await loadAppointments();
    } catch (error) {
        showAlert(error.message || 'Не удалось отменить приём.', true);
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
        weekday: 'short',
    }).format(value);
}
