import { api } from './api.js';

const statsRoot = document.querySelector('[data-doctor-stats]');
const nextRoot = document.querySelector('[data-doctor-next]');
const alertBox = document.querySelector('[data-doctor-overview-alert]');

if (statsRoot && nextRoot) {
    loadOverview();
}

async function loadOverview() {
    try {
        const [stats, appointments] = await Promise.all([
            api('/api/doctor/statistics'),
            api('/api/doctor/appointments'),
        ]);
        renderStats(stats);
        renderNext(appointments);
    } catch (error) {
        showAlert(error.message || 'Не удалось загрузить данные кабинета.', true);
    }
}

function renderStats(stats) {
    statsRoot.replaceChildren(
        statCard(stats.appointments, 'Всего приёмов'),
        statCard(stats.booked, 'Активные'),
        statCard(stats.completed, 'Завершено'),
        statCard(stats.approvedReviews, 'Отзывы'),
        statCard(stats.averageRating ? `★ ${stats.averageRating.toFixed(1)}` : '—', 'Рейтинг'),
    );
}

function renderNext(appointments) {
    const now = Date.now();
    const next = appointments
        .filter((appointment) => appointment.status === 'BOOKED'
            && new Date(appointment.startsAt).getTime() > now)
        .sort((a, b) => a.startsAt.localeCompare(b.startsAt))[0];

    nextRoot.replaceChildren();
    if (!next) {
        const empty = document.createElement('div');
        empty.className = 'empty-state';
        empty.innerHTML = '<strong>Предстоящих приёмов нет</strong><p>Свободные слоты можно создать в разделе «Расписание».</p>';
        nextRoot.append(empty);
        const link = document.createElement('a');
        link.className = 'btn btn-primary';
        link.href = '/doctor-schedule.html';
        link.textContent = 'Открыть расписание';
        nextRoot.append(link);
        return;
    }

    const name = document.createElement('h3');
    name.textContent = next.clientName;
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
    link.href = '/doctor-appointments.html';
    link.textContent = 'Все приёмы';
    nextRoot.append(name, specialty, meta, link);
}

function statCard(value, label) {
    const card = document.createElement('div');
    card.className = 'stat-card';
    const valueElement = document.createElement('strong');
    valueElement.className = 'stat-value';
    valueElement.textContent = value;
    const labelElement = document.createElement('span');
    labelElement.className = 'stat-label';
    labelElement.textContent = label;
    card.append(valueElement, labelElement);
    return card;
}

function showAlert(message, isError) {
    if (!alertBox) {
        return;
    }
    alertBox.textContent = message;
    alertBox.hidden = false;
    alertBox.classList.toggle('is-success', !isError);
}

function formatDate(date) {
    const value = new Date(`${date}T00:00:00`);
    return new Intl.DateTimeFormat('ru-RU', {
        day: 'numeric',
        month: 'long',
        weekday: 'short',
    }).format(value);
}
