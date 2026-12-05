import { api } from './api.js';

const form = document.querySelector('[data-doctor-search]');
const specialtySelect = document.querySelector('[data-specialty-select]');
const results = document.querySelector('[data-doctor-results]');
const status = document.querySelector('[data-catalog-status]');

if (form && results) {
    loadSpecialties();
    loadDoctors();

    form.addEventListener('submit', (event) => {
        event.preventDefault();
        loadDoctors();
    });

    async function loadSpecialties() {
        try {
            const specialties = await api('/api/public/specialties');
            for (const specialty of specialties) {
                const option = document.createElement('option');
                option.value = specialty.id;
                option.textContent = specialty.name;
                specialtySelect.append(option);
            }
        } catch (error) {
            console.error(error);
        }
    }

    async function loadDoctors() {
        const params = new URLSearchParams();
        const query = form.elements.query.value.trim();
        const specialtyId = specialtySelect.value;
        if (query) {
            params.set('query', query);
        }
        if (specialtyId) {
            params.set('specialtyId', specialtyId);
        }

        results.replaceChildren();
        setStatus('Загружаем врачей…', false);

        try {
            const doctors = await api(`/api/public/doctors?${params.toString()}`);
            if (doctors.length === 0) {
                setStatus('По вашему запросу врачи не найдены. Попробуйте изменить фильтры.', false);
                return;
            }
            setStatus('', false);
            const cards = await Promise.all(doctors.map(async (doctor) => {
                let slots = [];
                try {
                    slots = await api(`/api/public/doctors/${doctor.id}/slots`);
                } catch {
                    slots = [];
                }
                return createDoctorCard(doctor, slots);
            }));
            results.append(...cards);
        } catch (error) {
            console.error(error);
            setStatus(error.message || 'Не удалось загрузить список врачей.', true);
        }
    }

    /**
     * Карточка врача. Фото и имя — отдельные ссылки на /doctor.html?id=...
     * Клик по верхней части карточки тоже ведёт в карточку, но не мешает
     * кликам по кнопкам внутри.
     */
    function createDoctorCard(doctor, slots) {
        const card = document.createElement('article');
        card.className = 'doctor-card';

        const top = document.createElement('div');
        top.className = 'doctor-card-top doctor-card-top-link';
        // Запасной переход: если кликнули по пустому месту карточки.
        top.addEventListener('click', (event) => {
            if (event.target.closest('a, button')) {
                return;
            }
            window.location.assign(`/doctor.html?id=${doctor.id}`);
        });

        const photoLink = document.createElement('a');
        // Ссылка вокруг фото: работает и с клавиатуры, и с телефона.
        photoLink.className = 'doctor-photo-link';
        photoLink.href = `/doctor.html?id=${doctor.id}`;
        photoLink.title = `Открыть карточку врача ${doctor.fullName}`;
        photoLink.setAttribute('aria-label', `Открыть карточку врача ${doctor.fullName}`);

        if (doctor.photoUrl) {
            const photo = document.createElement('img');
            photo.className = 'doctor-photo';
            photo.src = doctor.photoUrl;
            photo.alt = doctor.fullName;
            photo.loading = 'lazy';
            photo.addEventListener('error', () => {
                photo.replaceWith(initialsAvatar(doctor.fullName));
            });
            photoLink.append(photo);
        } else {
            photoLink.append(initialsAvatar(doctor.fullName));
        }
        top.append(photoLink);

        const heading = document.createElement('div');
        const name = document.createElement('h3');
        const nameLink = document.createElement('a');
        // Отдельная ссылка на имени — основной способ открыть врача.
        nameLink.className = 'doctor-name-link';
        nameLink.href = `/doctor.html?id=${doctor.id}`;
        nameLink.title = `Открыть карточку врача ${doctor.fullName}`;
        nameLink.textContent = doctor.fullName;
        name.append(nameLink);
        const specialty = document.createElement('p');
        specialty.className = 'doctor-specialty';
        specialty.textContent = doctor.specialtyName;
        heading.append(name, specialty);
        top.append(heading);

        const meta = document.createElement('div');
        meta.className = 'doctor-meta';
        meta.append(
            pill(`Стаж ${doctor.experienceYears} ${yearsWord(doctor.experienceYears)}`),
            pill(ratingText(doctor))
        );

        const bio = document.createElement('p');
        bio.className = 'doctor-bio';
        bio.textContent = doctor.bio || 'Врач пока не добавил описание.';

        const slotsBlock = document.createElement('div');
        slotsBlock.className = 'doctor-card-slots';
        const slotsHead = document.createElement('div');
        slotsHead.className = 'doctor-card-slots-head';
        const slotsTitle = document.createElement('strong');
        slotsTitle.textContent = 'Ближайшее время';
        const slotsCount = document.createElement('span');
        slotsCount.textContent = slots.length ? `${slots.length} ${windowsWord(slots.length)}` : '';
        slotsHead.append(slotsTitle, slotsCount);
        slotsBlock.append(slotsHead);

        if (slots.length === 0) {
            const empty = document.createElement('p');
            empty.className = 'appointment-note';
            empty.textContent = 'Свободных окон пока нет';
            slotsBlock.append(empty);
        } else {
            const dateLabel = document.createElement('p');
            dateLabel.className = 'appointment-note';
            dateLabel.textContent = formatDay(slots[0].startsAt.slice(0, 10));
            slotsBlock.append(dateLabel);

            const row = document.createElement('div');
            row.className = 'doctor-card-slot-row';
            for (const slot of slots.slice(0, 3)) {
                const button = document.createElement('button');
                button.type = 'button';
                button.className = 'slot-button';
                button.textContent = slot.startsAt.slice(11, 16);
                button.addEventListener('click', () => {
                    window.location.assign(`/doctor.html?id=${doctor.id}`);
                });
                row.append(button);
            }
            slotsBlock.append(row);
        }

        const actions = document.createElement('div');
        actions.className = 'doctor-card-actions';
        const link = document.createElement('a');
        link.className = 'btn btn-primary';
        link.href = `/doctor.html?id=${doctor.id}`;
        link.textContent = slots.length ? 'Записаться' : 'Карточка врача';
        actions.append(link);

        card.append(top, meta, bio, slotsBlock, actions);
        return card;
    }

    function setStatus(message, isError) {
        status.textContent = message;
        status.classList.toggle('is-error', Boolean(isError));
        status.classList.toggle('hidden', !message);
    }
}

function initials(fullName) {
    return fullName
        .split(/\s+/)
        .filter(Boolean)
        .slice(0, 2)
        .map((part) => part[0].toUpperCase())
        .join('');
}

function initialsAvatar(fullName) {
    const avatar = document.createElement('span');
    avatar.className = 'doctor-avatar';
    avatar.textContent = initials(fullName);
    return avatar;
}

function ratingText(doctor) {
    if (!doctor.reviewCount) {
        return 'Пока нет отзывов';
    }
    return `★ ${doctor.rating.toFixed(1)} · ${doctor.reviewCount} ${reviewsWord(doctor.reviewCount)}`;
}

function yearsWord(years) {
    if (years % 10 === 1 && years % 100 !== 11) {
        return 'год';
    }
    if ([2, 3, 4].includes(years % 10) && ![12, 13, 14].includes(years % 100)) {
        return 'года';
    }
    return 'лет';
}

function reviewsWord(count) {
    if (count % 10 === 1 && count % 100 !== 11) {
        return 'отзыв';
    }
    if ([2, 3, 4].includes(count % 10) && ![12, 13, 14].includes(count % 100)) {
        return 'отзыва';
    }
    return 'отзывов';
}

function windowsWord(count) {
    if (count % 10 === 1 && count % 100 !== 11) {
        return 'окно';
    }
    if ([2, 3, 4].includes(count % 10) && ![12, 13, 14].includes(count % 100)) {
        return 'окна';
    }
    return 'окон';
}

function formatDay(date) {
    const value = new Date(`${date}T00:00:00`);
    return new Intl.DateTimeFormat('ru-RU', {
        day: 'numeric',
        month: 'long',
        weekday: 'short',
    }).format(value);
}

function pill(text) {
    const element = document.createElement('span');
    element.className = 'meta-pill';
    element.textContent = text;
    return element;
}
