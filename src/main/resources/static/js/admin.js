import { api } from './api.js';

const doctorForm = document.querySelector('[data-admin-doctor-form]');
const specialtyForm = document.querySelector('[data-specialty-form]');
const doctorsRoot = document.querySelector('[data-admin-doctors]');
const specialtyRoot = document.querySelector('[data-specialty-list]');
const doctorAlert = document.querySelector('[data-admin-doctor-alert]');
const specialtyAlert = document.querySelector('[data-specialty-alert]');
const schedulePanel = document.querySelector('[data-admin-schedule-panel]');
const scheduleTitle = document.querySelector('[data-admin-schedule-title]');
const scheduleForm = document.querySelector('[data-admin-slot-form]');
const scheduleList = document.querySelector('[data-admin-schedule-list]');
const scheduleAlert = document.querySelector('[data-admin-schedule-alert]');
const editDialog = document.querySelector('[data-admin-doctor-edit-dialog]');
const editForm = document.querySelector('[data-admin-doctor-edit-form]');
const editAlert = document.querySelector('[data-admin-doctor-edit-alert]');

let selectedDoctor = null;
let editingDoctor = null;

if (doctorForm && doctorsRoot) {
    loadSpecialties();
    loadDoctors();

    specialtyForm?.addEventListener('submit', async (event) => {
        event.preventDefault();
        specialtyAlert.hidden = true;
        try {
            const specialty = await api('/api/admin/specialties', {
                method: 'POST',
                body: JSON.stringify({
                    name: specialtyForm.elements.name.value,
                    description: specialtyForm.elements.description.value,
                }),
            });
            specialtyForm.reset();
            specialtyAlert.textContent = `Специальность «${specialty.name}» добавлена.`;
            specialtyAlert.hidden = false;
            specialtyAlert.classList.add('is-success');
            await loadSpecialties();
        } catch (error) {
            showError(specialtyAlert, error);
        }
    });

    doctorForm.addEventListener('submit', async (event) => {
        event.preventDefault();
        doctorAlert.hidden = true;
        try {
            const doctor = await api('/api/admin/doctors', {
                method: 'POST',
                body: JSON.stringify({
                    fullName: doctorForm.elements.fullName.value,
                    email: doctorForm.elements.email.value,
                    phone: doctorForm.elements.phone.value,
                    password: doctorForm.elements.password.value,
                    specialtyId: Number(doctorForm.elements.specialtyId.value),
                    experienceYears: Number(doctorForm.elements.experienceYears.value),
                    bio: doctorForm.elements.bio.value,
                    photoUrl: doctorForm.elements.photoUrl.value,
                }),
            });
            doctorForm.reset();
            doctorAlert.textContent = `Врач ${doctor.fullName} добавлен.`;
            doctorAlert.hidden = false;
            doctorAlert.classList.add('is-success');
            await loadDoctors();
        } catch (error) {
            showError(doctorAlert, error);
        }
    });

    doctorsRoot.addEventListener('click', (event) => {
        const editButton = event.target.closest('[data-edit-doctor]');
        if (editButton) {
            openEdit(JSON.parse(editButton.dataset.editDoctor));
            return;
        }
        const scheduleButton = event.target.closest('[data-open-schedule]');
        if (scheduleButton) {
            openSchedule(JSON.parse(scheduleButton.dataset.doctor));
        }
    });

    editDialog?.addEventListener('click', (event) => {
        if (event.target === editDialog || event.target.closest('[data-close-edit-dialog]')) {
            editDialog.close();
        }
    });

    editForm?.addEventListener('submit', async (event) => {
        event.preventDefault();
        if (!editingDoctor) {
            return;
        }
        editAlert.hidden = true;
        try {
            const updated = await api(`/api/admin/doctors/${editingDoctor.id}`, {
                method: 'PUT',
                body: JSON.stringify({
                    fullName: editForm.elements.fullName.value,
                    phone: editForm.elements.phone.value,
                    specialtyId: Number(editForm.elements.specialtyId.value),
                    experienceYears: Number(editForm.elements.experienceYears.value),
                    bio: editForm.elements.bio.value,
                    photoUrl: editForm.elements.photoUrl.value,
                    active: editForm.elements.active.checked,
                }),
            });
            editDialog.close();
            doctorAlert.textContent = `Карточка врача ${updated.fullName} обновлена.`;
            doctorAlert.hidden = false;
            doctorAlert.classList.add('is-success');
            await loadDoctors();
        } catch (error) {
            showError(editAlert, error);
        }
    });

    scheduleForm?.addEventListener('submit', async (event) => {
        event.preventDefault();
        if (!selectedDoctor) {
            return;
        }
        scheduleAlert.hidden = true;
        try {
            const result = await api(`/api/admin/doctors/${selectedDoctor.id}/slots`, {
                method: 'POST',
                body: JSON.stringify({
                    date: scheduleForm.elements.date.value,
                    startTime: scheduleForm.elements.startTime.value,
                    endTime: scheduleForm.elements.endTime.value,
                    slotMinutes: Number(scheduleForm.elements.slotMinutes.value),
                }),
            });
            scheduleAlert.textContent = `Создано ${result.created}, пропущено ${result.skipped}.`;
            scheduleAlert.hidden = false;
            scheduleAlert.classList.add('is-success');
            await loadSchedule();
        } catch (error) {
            showError(scheduleAlert, error);
        }
    });

    scheduleList?.addEventListener('click', async (event) => {
        const button = event.target.closest('[data-admin-delete-slot]');
        if (!button || !selectedDoctor) {
            return;
        }
        if (!window.confirm('Удалить этот свободный слот?')) {
            return;
        }
        button.disabled = true;
        try {
            await api(`/api/admin/doctors/${selectedDoctor.id}/slots/${button.dataset.adminDeleteSlot}`, {
                method: 'DELETE',
            });
            await loadSchedule();
        } catch (error) {
            showError(scheduleAlert, error);
            button.disabled = false;
        }
    });

    async function loadSpecialties() {
        try {
            const specialties = await api('/api/admin/specialties');
            const select = doctorForm.elements.specialtyId;
            const editSelect = editForm?.elements.specialtyId;
            const current = select.value;
            const currentEdit = editSelect?.value;
            select.replaceChildren(new Option('Выберите специальность', ''));
            editSelect?.replaceChildren(new Option('Выберите специальность', ''));
            specialtyRoot.replaceChildren();
            for (const specialty of specialties) {
                select.append(new Option(specialty.name, specialty.id));
                editSelect?.append(new Option(specialty.name, specialty.id));
                const chip = document.createElement('span');
                chip.className = 'specialty-chip';
                chip.textContent = specialty.name;
                specialtyRoot.append(chip);
            }
            if (current) {
                select.value = current;
            }
            if (currentEdit && editSelect) {
                editSelect.value = currentEdit;
            }
        } catch (error) {
            console.error(error);
        }
    }

    async function loadDoctors() {
        doctorsRoot.replaceChildren(createRowMessage('Загружаем врачей…'));
        try {
            const doctors = await api('/api/admin/doctors');
            doctorsRoot.replaceChildren();
            if (!doctors.length) {
                doctorsRoot.append(createRowMessage('Врачей пока нет.'));
                return;
            }
            for (const doctor of doctors) {
                const row = document.createElement('tr');
                row.append(
                    doctorNameCell(doctor),
                    cell(doctor.specialtyName),
                    cell(`${doctor.experienceYears} лет`),
                    cell(doctor.email),
                    statusCell(doctor.active),
                );
                const actionCell = document.createElement('td');
                actionCell.className = 'admin-row-actions';
                const scheduleButton = document.createElement('button');
                scheduleButton.type = 'button';
                scheduleButton.className = 'btn btn-ghost btn-small';
                scheduleButton.textContent = 'Расписание';
                scheduleButton.dataset.openSchedule = 'true';
                scheduleButton.dataset.doctor = JSON.stringify(doctor);
                const editButton = document.createElement('button');
                editButton.type = 'button';
                editButton.className = 'btn btn-ghost btn-small';
                editButton.textContent = 'Редактировать';
                editButton.dataset.editDoctor = JSON.stringify(doctor);
                actionCell.append(scheduleButton, editButton);
                row.append(actionCell);
                doctorsRoot.append(row);
            }
        } catch (error) {
            doctorsRoot.replaceChildren(createRowMessage(error.message || 'Не удалось загрузить врачей.', true));
        }
    }

    function openEdit(doctor) {
        editingDoctor = doctor;
        editForm.elements.fullName.value = doctor.fullName;
        editForm.elements.phone.value = doctor.phone;
        editForm.elements.specialtyId.value = String(doctor.specialtyId);
        editForm.elements.experienceYears.value = String(doctor.experienceYears);
        editForm.elements.bio.value = doctor.bio ?? '';
        editForm.elements.photoUrl.value = doctor.photoUrl ?? '';
        editForm.elements.active.checked = Boolean(doctor.active);
        editAlert.hidden = true;
        editDialog.showModal();
    }

    function doctorNameCell(doctor) {
        const element = document.createElement('td');
        const wrapper = document.createElement('div');
        wrapper.className = 'admin-doctor-cell';
        if (doctor.photoUrl) {
            const image = document.createElement('img');
            image.className = 'admin-doctor-thumb';
            image.src = doctor.photoUrl;
            image.alt = doctor.fullName;
            image.loading = 'lazy';
            wrapper.append(image);
        }
        const name = document.createElement('span');
        name.textContent = doctor.fullName;
        wrapper.append(name);
        element.append(wrapper);
        return element;
    }

    function openSchedule(doctor) {
        selectedDoctor = doctor;
        schedulePanel.hidden = false;
        scheduleTitle.textContent = `Расписание: ${doctor.fullName}`;
        const tomorrow = new Date();
        tomorrow.setDate(tomorrow.getDate() + 1);
        scheduleForm.elements.date.value = toIsoDate(tomorrow);
        scheduleForm.elements.startTime.value = '09:00';
        scheduleForm.elements.endTime.value = '12:00';
        scheduleAlert.hidden = true;
        loadSchedule();
        schedulePanel.scrollIntoView({ behavior: 'smooth', block: 'start' });
    }

    async function loadSchedule() {
        if (!selectedDoctor) {
            return;
        }
        scheduleList.replaceChildren(createMessage('Загружаем расписание…'));
        try {
            const from = new Date();
            const to = new Date();
            to.setDate(to.getDate() + 14);
            const slots = await api(
                `/api/admin/doctors/${selectedDoctor.id}/schedule?from=${toIsoDate(from)}&to=${toIsoDate(to)}`,
            );
            renderSchedule(slots);
        } catch (error) {
            scheduleList.replaceChildren(createMessage(error.message || 'Не удалось загрузить расписание.', true));
        }
    }

    function renderSchedule(slots) {
        scheduleList.replaceChildren();
        if (!slots.length) {
            scheduleList.append(createMessage('Слотов пока нет.'));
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
                const button = document.createElement('button');
                button.type = 'button';
                button.className = 'btn btn-ghost btn-small';
                button.textContent = 'Удалить';
                button.dataset.adminDeleteSlot = slot.id;
                actions.append(button);
            }

            row.append(time, status, actions);
            scheduleList.append(row);
        }
    }

    function cell(text) {
        const element = document.createElement('td');
        element.textContent = text;
        return element;
    }

    function statusCell(active) {
        const element = document.createElement('td');
        const badge = document.createElement('span');
        badge.className = active ? 'badge badge-success' : 'badge badge-muted';
        badge.textContent = active ? 'Активен' : 'Отключён';
        element.append(badge);
        return element;
    }

    function createRowMessage(text, isError = false) {
        const row = document.createElement('tr');
        const cell = document.createElement('td');
        cell.colSpan = 6;
        cell.className = `empty-state${isError ? ' is-error' : ''}`;
        cell.textContent = text;
        row.append(cell);
        return row;
    }

    function createMessage(text, isError = false) {
        const element = document.createElement('p');
        element.className = `empty-state${isError ? ' is-error' : ''}`;
        element.textContent = text;
        return element;
    }

    function showError(element, error) {
        element.textContent = error.message || 'Не удалось выполнить действие.';
        element.hidden = false;
        element.classList.remove('is-success');
    }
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
