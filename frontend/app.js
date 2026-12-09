const API_BASE_URL = "http://localhost:8080/api/tickets";

let allTickets = [];
let activeFilter = "ALL";

// DOM references
const ticketForm = document.getElementById("ticketForm");
const titleInput = document.getElementById("ticketTitle");
const descriptionInput = document.getElementById("ticketDescription");
const submitBtn = document.getElementById("submitBtn");
const submitBtnText = document.getElementById("submitBtnText");
const loadingBanner = document.getElementById("loadingBanner");
const alertBanner = document.getElementById("alertBanner");

const ticketsList = document.getElementById("ticketsList");
const searchInput = document.getElementById("searchInput");
const refreshBtn = document.getElementById("refreshBtn");
const filterButtons = document.querySelectorAll(".tab-btn");

const statTotal = document.getElementById("statTotal");
const statOpen = document.getElementById("statOpen");
const statResolved = document.getElementById("statResolved");

document.addEventListener("DOMContentLoaded", () => {
    loadTickets();
    wireEventListeners();
});

function wireEventListeners() {
    ticketForm.addEventListener("submit", handleCreateTicket);

    filterButtons.forEach((btn) => {
        btn.addEventListener("click", () => {
            filterButtons.forEach((b) => {
                b.classList.remove("active");
                b.setAttribute("aria-selected", "false");
            });
            btn.classList.add("active");
            btn.setAttribute("aria-selected", "true");
            activeFilter = btn.dataset.filter || "ALL";
            renderTickets();
        });
    });

    searchInput.addEventListener("input", renderTickets);
    refreshBtn.addEventListener("click", loadTickets);
}

/**
 * Fetches all tickets from the Java backend via GET /api/tickets.
 */
async function loadTickets() {
    try {
        const response = await fetch(API_BASE_URL);
        if (!response.ok) {
            throw new Error(`Server returned HTTP ${response.status}`);
        }
        allTickets = await response.json();
        updateStats();
        renderTickets();
    } catch (error) {
        console.error("Failed to load tickets:", error);
        ticketsList.innerHTML = `
            <div class="empty-state">
                Unable to reach backend at <code>${escapeHtml(API_BASE_URL)}</code>.<br>
                Make sure the Java server is running and MySQL is connected.
            </div>
        `;
        showAlert(`Failed to fetch tickets: ${error.message}`, "error");
    }
}

/**
 * Submits a new bug/support ticket via POST /api/tickets and triggers AI triage.
 */
async function handleCreateTicket(event) {
    event.preventDefault();
    clearAlert();

    const title = titleInput.value.trim();
    const description = descriptionInput.value.trim();

    if (!title || !description) {
        showAlert("Please provide both a title and a detailed description.", "error");
        return;
    }

    setLoadingState(true);

    try {
        const response = await fetch(API_BASE_URL, {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ title, description })
        });

        const payload = await response.json();
        if (!response.ok) {
            throw new Error(payload.error || `Request failed with HTTP ${response.status}`);
        }

        ticketForm.reset();
        showAlert(`Ticket #${payload.id} created and triaged (Severity: ${payload.severity}).`, "success");
        await loadTickets();
    } catch (error) {
        console.error("Failed to create ticket:", error);
        showAlert(`Could not submit ticket: ${error.message}`, "error");
    } finally {
        setLoadingState(false);
    }
}

/**
 * Marks a ticket as RESOLVED via PUT /api/tickets?id={id}.
 */
async function markTicketResolved(id) {
    clearAlert();
    try {
        const response = await fetch(`${API_BASE_URL}?id=${encodeURIComponent(id)}`, {
            method: "PUT"
        });
        const payload = await response.json();
        if (!response.ok) {
            throw new Error(payload.error || `Failed with HTTP ${response.status}`);
        }
        showAlert(`Ticket #${id} marked as RESOLVED.`, "success");
        await loadTickets();
    } catch (error) {
        console.error("Failed to update ticket:", error);
        showAlert(`Failed to resolve ticket #${id}: ${error.message}`, "error");
    }
}

/**
 * Deletes a ticket via DELETE /api/tickets?id={id}.
 */
async function deleteTicket(id) {
    clearAlert();
    if (!confirm(`Delete ticket #${id}? This action cannot be undone.`)) {
        return;
    }

    try {
        const response = await fetch(`${API_BASE_URL}?id=${encodeURIComponent(id)}`, {
            method: "DELETE"
        });
        const payload = await response.json();
        if (!response.ok) {
            throw new Error(payload.error || `Failed with HTTP ${response.status}`);
        }
        showAlert(`Ticket #${id} deleted.`, "success");
        await loadTickets();
    } catch (error) {
        console.error("Failed to delete ticket:", error);
        showAlert(`Failed to delete ticket #${id}: ${error.message}`, "error");
    }
}

/**
 * Renders the filtered and searched ticket cards into the queue container.
 */
function renderTickets() {
    const query = searchInput.value.trim().toLowerCase();

    const filtered = allTickets.filter((ticket) => {
        const status = (ticket.status || "OPEN").toUpperCase();
        if (activeFilter !== "ALL" && status !== activeFilter) {
            return false;
        }
        if (!query) {
            return true;
        }
        const searchable = [
            String(ticket.id || ""),
            ticket.title || "",
            ticket.description || "",
            ticket.severity || "",
            ticket.ai_analysis || "",
            status
        ].join(" ").toLowerCase();

        return searchable.includes(query);
    });

    if (filtered.length === 0) {
        ticketsList.innerHTML = `
            <div class="empty-state">
                No tickets match the current filter${query ? ` for "${escapeHtml(query)}"` : ""}.
            </div>
        `;
        return;
    }

    ticketsList.innerHTML = filtered.map(buildTicketCardHtml).join("");

    // Attach action handlers cleanly without inline JS
    ticketsList.querySelectorAll("[data-resolve-id]").forEach((btn) => {
        btn.addEventListener("click", () => markTicketResolved(btn.dataset.resolveId));
    });
    ticketsList.querySelectorAll("[data-delete-id]").forEach((btn) => {
        btn.addEventListener("click", () => deleteTicket(btn.dataset.deleteId));
    });
}

function buildTicketCardHtml(ticket) {
    const status = (ticket.status || "OPEN").toUpperCase();
    const isResolved = status === "RESOLVED";
    const severity = ticket.severity || "Medium";
    const severityClass = getSeverityBadgeClass(severity);
    const formattedDate = formatTimestamp(ticket.created_at);

    return `
        <article class="ticket-card ${isResolved ? "is-resolved" : ""}">
            <div class="ticket-header">
                <div class="ticket-title-row">
                    <span class="ticket-id">#${escapeHtml(String(ticket.id))}</span>
                    <h3 class="ticket-title">${escapeHtml(ticket.title)}</h3>
                </div>
                <div class="badges">
                    <span class="badge ${severityClass}">${escapeHtml(severity)} Severity</span>
                    <span class="badge ${isResolved ? "badge-resolved" : "badge-open"}">${escapeHtml(status)}</span>
                </div>
            </div>

            <p class="ticket-description">${escapeHtml(ticket.description)}</p>

            <div class="ai-box">
                <div class="ai-box-header">AI Triage &amp; Verification Suggestions</div>
                <div class="ai-box-content">${escapeHtml(ticket.ai_analysis || "No AI analysis available.")}</div>
            </div>

            <div class="ticket-footer">
                <span class="ticket-meta">${formattedDate ? `Created: ${escapeHtml(formattedDate)}` : ""}</span>
                <div class="ticket-actions">
                    ${isResolved ? "" : `
                        <button type="button" class="btn btn-success" data-resolve-id="${escapeHtml(String(ticket.id))}">
                            Mark Resolved
                        </button>
                    `}
                    <button type="button" class="btn btn-danger" data-delete-id="${escapeHtml(String(ticket.id))}">
                        Delete
                    </button>
                </div>
            </div>
        </article>
    `;
}

function updateStats() {
    const total = allTickets.length;
    const resolved = allTickets.filter((t) => (t.status || "").toUpperCase() === "RESOLVED").length;
    const open = total - resolved;

    statTotal.textContent = String(total);
    statOpen.textContent = String(open);
    statResolved.textContent = String(resolved);
}

function setLoadingState(isLoading) {
    submitBtn.disabled = isLoading;
    submitBtnText.textContent = isLoading ? "Analyzing with AI..." : "Submit & Triage with AI";
    loadingBanner.classList.toggle("hidden", !isLoading);
}

function showAlert(message, type) {
    alertBanner.textContent = message;
    alertBanner.className = `alert-banner ${type === "error" ? "alert-error" : "alert-success"}`;
}

function clearAlert() {
    alertBanner.className = "alert-banner hidden";
    alertBanner.textContent = "";
}

function getSeverityBadgeClass(severity) {
    const normalized = (severity || "").toLowerCase();
    if (normalized.includes("high")) {
        return "badge-high";
    }
    if (normalized.includes("low")) {
        return "badge-low";
    }
    return "badge-medium";
}

function formatTimestamp(isoString) {
    if (!isoString) {
        return "";
    }
    const date = new Date(isoString);
    if (Number.isNaN(date.getTime())) {
        return isoString;
    }
    return date.toLocaleString();
}

function escapeHtml(text) {
    const div = document.createElement("div");
    div.textContent = text == null ? "" : String(text);
    return div.innerHTML;
}

