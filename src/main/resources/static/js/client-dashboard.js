import { api } from './api.js';

const root = document.querySelector('[data-next-appointment]');

if (root) {
    loadNextAppointment();
}

async function loadNextAppointment() {
    try {
        const appointments = await api('/api/client/appointments');
        const now = Date.now();
        const next = appointments
            .filter((appointment) => appointment.status === 'BOOKED'
                && new Date(appointment.startsAt).getTime() > now)
            .sort((a, b) => a.startsAt.localeCompare(b.startsAt))[0];

        root.replaceChildren();
        if (!next) {
            const empty = document.createElement('div');
            empty.className = 'empty-state';
            empty.innerHTML = '<strong>Предстоящих приёмов нет</strong><p>Найдите врача и выберите свободное время.</p>';
            root.append(empty);
            const link = document.createElement('a');
            link.className = 'btn btn-primary';
            link.href = '/#search';
            link.textContent = 'Найти врача';
            root.append(link);
            return;
        }

        const doctor = document.createElement('h3');
        doctor.textContent = next.doctorName;
        const specialty = document.createElement('p');
        specialty.textContent = next.specialtyName;
        const meta = document.createElement('div');
        meta.className = 'next-appointment-meta';
        const date = document.createElement('span');
        date.textContent = formatDate(next.startsAt.slice(0, 10));
        const time = document.createElement('span');
        time.textContent = `${next.startsAt.slice(11, 16)}–${next.endsAt.slice(11, 16)}`;
        const status = document.createElement('span');
        status.textContent = next.statusTitle;
        meta.append(date, time, status);
        const link = document.createElement('a');
        link.className = 'btn btn-ghost';
        link.href = '/client-appointments.html';
        link.textContent = 'Подробнее';
        root.append(doctor, specialty, meta, link);
    } catch (error) {
        root.replaceChildren();
        const message = document.createElement('p');
        message.className = 'empty-state is-error';
        message.textContent = error.message || 'Не удалось загрузить приём.';
        root.append(message);
    }
}

function formatDate(date) {
    const value = new Date(`${date}T00:00:00`);
    return new Intl.DateTimeFormat('ru-RU', {
        day: 'numeric',
        month: 'long',
        weekday: 'short',
    }).format(value);
}
