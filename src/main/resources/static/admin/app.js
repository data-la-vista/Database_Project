(() => {
  "use strict";

  const ALEXANDRIA_CENTER = [31.2001, 29.9187];
  const TOKEN_STORAGE_KEY = "dispatch_admin_jwt";
  const USER_STORAGE_KEY = "dispatch_admin_user";
  const HEARTBEAT_MS = 30_000;
  const BASE_BACKOFF_MS = 1_000;
  const MAX_BACKOFF_MS = 30_000;

  const SEVERITY_COLORS = {
    1: "#8A909C",
    2: "#B2A26E",
    3: "#C48641",
    4: "#B5553A",
    5: "#A83337",
  };

  // Application State
  const state = {
    token: sessionStorage.getItem(TOKEN_STORAGE_KEY) || null,
    user: JSON.parse(sessionStorage.getItem(USER_STORAGE_KEY) || "null"),
    operators: new Map(), // operatorId -> operator object
    incidents: new Map(), // incidentId -> incident object
    operatorMarkers: new Map(),
    incidentMarkers: new Map(),
    assignmentLines: new Map(), // incidentId -> L.Polyline
    ws: null,
    reconnectAttempts: 0,
    reconnectTimer: null,
    heartbeatTimer: null,
    analyticsDebounceTimer: null,
    manualClose: false,
    darkTiles: true,
    wsEventCount: 0,
    scriptPollTimer: null,
    scriptRunning: false,
    scriptLastLogCount: 0,
    scriptRefreshedAfterReset: false,
  };

  // DOM References
  const el = {
    loginOverlay: document.getElementById("login-overlay"),
    loginForm: document.getElementById("login-form"),
    emailInput: document.getElementById("email-input"),
    passwordInput: document.getElementById("password-input"),
    loginError: document.getElementById("login-error"),
    loginBtn: document.getElementById("login-btn"),
    appShell: document.getElementById("app-shell"),
    adminIdentity: document.getElementById("admin-identity"),
    wsBadge: document.getElementById("ws-badge"),
    wsStatusText: document.getElementById("ws-status-text"),
    lastSyncLabel: document.getElementById("last-sync-label"),
    toggleOperators: document.getElementById("toggle-operators"),
    toggleIncidents: document.getElementById("toggle-incidents"),
    toggleLines: document.getElementById("toggle-lines"),
    toggleResolved: document.getElementById("toggle-resolved"),
    btnTileMode: document.getElementById("btn-tile-mode"),
    scriptSelect: document.getElementById("script-select"),
    btnDispatch: document.getElementById("btn-dispatch"),
    btnStopScript: document.getElementById("btn-stop-script"),
    btnRefresh: document.getElementById("btn-refresh"),
    btnLogout: document.getElementById("btn-logout"),
    activeAssignmentsPill: document.getElementById("active-assignments-pill"),
    kpiPending: document.getElementById("kpi-pending"),
    kpiAssigned: document.getElementById("kpi-assigned"),
    kpiArrived: document.getElementById("kpi-arrived"),
    kpiResolved: document.getElementById("kpi-resolved"),
    kpiOpAvail: document.getElementById("kpi-op-avail"),
    kpiOpBusy: document.getElementById("kpi-op-busy"),
    kpiOpOff: document.getElementById("kpi-op-off"),
    arrivedSamplePill: document.getElementById("arrived-sample-pill"),
    rtMin: document.getElementById("rt-min"),
    rtAvg: document.getElementById("rt-avg"),
    rtMax: document.getElementById("rt-max"),
    rtDispatchAvg: document.getElementById("rt-dispatch-avg"),
    rtResolveAvg: document.getElementById("rt-resolve-avg"),
    utilInstantPill: document.getElementById("util-instant-pill"),
    utilInstant: document.getElementById("util-instant"),
    utilTimeAvg: document.getElementById("util-time-avg"),
    topOperatorsList: document.getElementById("top-operators-list"),
    hourlyChart: document.getElementById("hourly-chart"),
    eventCounterPill: document.getElementById("event-counter-pill"),
    eventFeed: document.getElementById("event-feed"),
  };

  // Leaflet Map + Layers
  let map = null;
  let darkLayer = null;
  let osmLayer = null;
  let operatorLayer = null;
  let incidentLayer = null;
  let linkLayer = null;

  function initMap() {
    if (map) return;
    map = L.map("map", { zoomControl: true, preferCanvas: true }).setView(ALEXANDRIA_CENTER, 14);

    darkLayer = L.tileLayer("https://tile.openstreetmap.org/{z}/{x}/{y}.png", {
      maxZoom: 19,
      className: "osm-dark-tiles",
      attribution: "&copy; OpenStreetMap contributors",
    });
    osmLayer = L.tileLayer("https://tile.openstreetmap.org/{z}/{x}/{y}.png", {
      maxZoom: 19,
      attribution: "&copy; OpenStreetMap contributors",
    });

    darkLayer.addTo(map);
    linkLayer = L.layerGroup().addTo(map);
    incidentLayer = L.layerGroup().addTo(map);
    operatorLayer = L.layerGroup().addTo(map);
  }

  // Auth & HTTP Helpers
  async function apiFetch(path, options = {}) {
    const headers = Object.assign({ "Content-Type": "application/json" }, options.headers || {});
    if (state.token) {
      headers["Authorization"] = `Bearer ${state.token}`;
    }
    const resp = await fetch(path, { ...options, headers });
    if (resp.status === 401) {
      logout("Session expired. Please sign in again.");
      throw new Error("Unauthorized");
    }
    if (!resp.ok) {
      let msg = `HTTP ${resp.status}`;
      try {
        const errBody = await resp.json();
        if (errBody.message) msg = errBody.message;
      } catch (_) { /* ignore */ }
      throw new Error(msg);
    }
    return resp.json();
  }

  function setWsBadge(mode, text) {
    el.wsBadge.className = `ws-badge ws-${mode}`;
    el.wsStatusText.textContent = text;
  }

  function formatSeconds(sec) {
    if (sec === null || sec === undefined || Number.isNaN(Number(sec))) return "--";
    const s = Math.round(Number(sec));
    if (s < 60) return `${s}s`;
    const m = Math.floor(s / 60);
    const rem = s % 60;
    return `${m}m ${String(rem).padStart(2, "0")}s`;
  }

  function padCode(prefix, id, width = 2) {
    return `${prefix}${String(id).padStart(width, "0")}`;
  }

  // Hydrate Full State from REST APIs (Called on Connect, Reconnect, and Manual Refresh)
  async function hydrateAll() {
    try {
      const [incidents, operators, stats, analytics] = await Promise.all([
        apiFetch("/api/admin/incidents"),
        apiFetch("/api/admin/operators"),
        apiFetch("/api/admin/stats"),
        apiFetch("/api/admin/analytics"),
      ]);

      state.incidents.clear();
      incidents.forEach((inc) => state.incidents.set(inc.incidentId, inc));

      state.operators.clear();
      operators.forEach((op) => state.operators.set(op.operatorId, op));

      rebuildAllMapLayers();
      renderQueueAndFleetStats(stats);
      renderAnalytics(analytics);
      el.lastSyncLabel.textContent = `Sync: ${new Date().toLocaleTimeString()}`;
    } catch (err) {
      console.error("Hydration failed:", err);
    }
  }

  function scheduleAnalyticsRefresh() {
    if (state.analyticsDebounceTimer) return;
    state.analyticsDebounceTimer = setTimeout(async () => {
      state.analyticsDebounceTimer = null;
      try {
        const [stats, analytics] = await Promise.all([
          apiFetch("/api/admin/stats"),
          apiFetch("/api/admin/analytics"),
        ]);
        renderQueueAndFleetStats(stats);
        renderAnalytics(analytics);
        el.lastSyncLabel.textContent = `Sync: ${new Date().toLocaleTimeString()}`;
      } catch (_) { /* retry on next event or reconnect */ }
    }, 1_500);
  }

  // Rendering: Map Markers & Assignment Lines
  function createOperatorIcon(op) {
    const status = (op.status || "OFF_DUTY").toUpperCase();
    const cls = status === "BUSY" ? "busy" : status === "AVAILABLE" ? "avail" : "off";
    return L.divIcon({
      className: "",
      html: `<div class="op-marker ${cls}"><span>▲</span><span>${padCode("OP-", op.operatorId)}</span></div>`,
      iconSize: [58, 22],
      iconAnchor: [29, 11],
    });
  }

  function operatorPopupHtml(op) {
    const lat = op.latitude != null ? op.latitude.toFixed(5) : "--";
    const lng = op.longitude != null ? op.longitude.toFixed(5) : "--";
    return `
      <strong>${padCode("OP-", op.operatorId)} • ${op.fullName || "Unit"}</strong><br/>
      Status: <b>${op.status}</b><br/>
      GPS: <code>${lat}, ${lng}</code><br/>
      Active Incident: ${op.activeIncidentId ? padCode("#", op.activeIncidentId, 4) : "None"}
    `;
  }

  function upsertOperatorMarker(op) {
    if (op.latitude == null || op.longitude == null) return;
    const latLng = [op.latitude, op.longitude];
    let marker = state.operatorMarkers.get(op.operatorId);
    if (!marker) {
      marker = L.marker(latLng, { icon: createOperatorIcon(op) });
      marker.bindPopup(operatorPopupHtml(op));
      marker.addTo(operatorLayer);
      state.operatorMarkers.set(op.operatorId, marker);
    } else {
      marker.setLatLng(latLng);
      marker.setIcon(createOperatorIcon(op));
      marker.setPopupContent(operatorPopupHtml(op));
    }
  }

  function createIncidentIcon(inc) {
    const color = SEVERITY_COLORS[inc.severity] || SEVERITY_COLORS[3];
    const status = (inc.status || "PENDING").toUpperCase();
    const statusCls = status === "PENDING" ? "pending" : status === "RESOLVED" ? "resolved" : "active";
    return L.divIcon({
      className: "",
      html: `<div class="inc-marker ${statusCls}" style="border-color:${color};background:${color}28;">
               <span class="inc-core" style="background:${color};"></span>
             </div>`,
      iconSize: [24, 24],
      iconAnchor: [12, 12],
    });
  }

  function incidentPopupHtml(inc) {
    const assignedOp = inc.assignment?.operatorId ?? inc.operatorUserId ?? null;
    return `
      <strong>${padCode("#", inc.incidentId, 4)} • Severity ${inc.severity}</strong><br/>
      Status: <b>${inc.status}</b><br/>
      ${inc.description ? `${escapeHtml(inc.description)}<br/>` : ""}
      Unit: ${assignedOp ? padCode("OP-", assignedOp) : "Unassigned"}<br/>
      GPS: <code>${Number(inc.latitude).toFixed(5)}, ${Number(inc.longitude).toFixed(5)}</code>
    `;
  }

  function upsertIncidentMarker(inc) {
    if (inc.latitude == null || inc.longitude == null) return;
    const showResolved = el.toggleResolved.checked;
    const isResolved = (inc.status || "").toUpperCase() === "RESOLVED";
    let marker = state.incidentMarkers.get(inc.incidentId);

    if (isResolved && !showResolved) {
      if (marker) {
        incidentLayer.removeLayer(marker);
        state.incidentMarkers.delete(inc.incidentId);
      }
      return;
    }

    const latLng = [inc.latitude, inc.longitude];
    if (!marker) {
      marker = L.marker(latLng, { icon: createIncidentIcon(inc) });
      marker.bindPopup(incidentPopupHtml(inc));
      marker.addTo(incidentLayer);
      state.incidentMarkers.set(inc.incidentId, marker);
    } else {
      marker.setLatLng(latLng);
      marker.setIcon(createIncidentIcon(inc));
      marker.setPopupContent(incidentPopupHtml(inc));
    }
  }

  function refreshAssignmentLine(incidentId) {
    const existing = state.assignmentLines.get(incidentId);
    const inc = state.incidents.get(incidentId);
    const status = inc ? (inc.status || "").toUpperCase() : "";
    const opId = inc?.assignment?.operatorId ?? inc?.operatorUserId ?? null;
    const op = opId != null ? state.operators.get(opId) : null;

    if (!inc || !op || (status !== "ASSIGNED" && status !== "ARRIVED") ||
        op.latitude == null || op.longitude == null || inc.latitude == null || inc.longitude == null) {
      if (existing) {
        linkLayer.removeLayer(existing);
        state.assignmentLines.delete(incidentId);
      }
      return;
    }

    const coords = [[op.latitude, op.longitude], [inc.latitude, inc.longitude]];
    if (!existing) {
      const poly = L.polyline(coords, {
        color: "#5889C4",
        weight: 2.5,
        opacity: 0.85,
        dashArray: "6, 6",
      }).addTo(linkLayer);
      state.assignmentLines.set(incidentId, poly);
    } else {
      existing.setLatLngs(coords);
    }
  }

  function rebuildAllMapLayers() {
    operatorLayer.clearLayers();
    incidentLayer.clearLayers();
    linkLayer.clearLayers();
    state.operatorMarkers.clear();
    state.incidentMarkers.clear();
    state.assignmentLines.clear();

    for (const op of state.operators.values()) {
      upsertOperatorMarker(op);
    }
    for (const inc of state.incidents.values()) {
      upsertIncidentMarker(inc);
      refreshAssignmentLine(inc.incidentId);
    }
  }

  // Rendering: Stats & SQL Analytics Panel
  function renderQueueAndFleetStats(stats) {
    const inc = stats.incidentsByStatus || {};
    const ops = stats.operatorsByStatus || {};
    el.kpiPending.textContent = inc.PENDING ?? 0;
    el.kpiAssigned.textContent = inc.ASSIGNED ?? 0;
    el.kpiArrived.textContent = inc.ARRIVED ?? 0;
    el.kpiResolved.textContent = inc.RESOLVED ?? 0;
    el.kpiOpAvail.textContent = ops.AVAILABLE ?? 0;
    el.kpiOpBusy.textContent = ops.BUSY ?? 0;
    el.kpiOpOff.textContent = ops.OFF_DUTY ?? 0;
    el.activeAssignmentsPill.textContent = `${stats.activeAssignments ?? 0} ACTIVE`;
  }

  function renderLocalCountsFallback() {
    let pending = 0, assigned = 0, arrived = 0, resolved = 0;
    for (const inc of state.incidents.values()) {
      const s = (inc.status || "").toUpperCase();
      if (s === "PENDING") pending++;
      else if (s === "ASSIGNED") assigned++;
      else if (s === "ARRIVED") arrived++;
      else if (s === "RESOLVED") resolved++;
    }
    let avail = 0, busy = 0, off = 0;
    for (const op of state.operators.values()) {
      const s = (op.status || "").toUpperCase();
      if (s === "AVAILABLE") avail++;
      else if (s === "BUSY") busy++;
      else off++;
    }
    el.kpiPending.textContent = pending;
    el.kpiAssigned.textContent = assigned;
    el.kpiArrived.textContent = arrived;
    el.kpiResolved.textContent = resolved;
    el.kpiOpAvail.textContent = avail;
    el.kpiOpBusy.textContent = busy;
    el.kpiOpOff.textContent = off;
    el.activeAssignmentsPill.textContent = `${assigned + arrived} ACTIVE`;
  }

  function renderAnalytics(analytics) {
    const rt = analytics.responseTimes || {};
    el.arrivedSamplePill.textContent = `${rt.arrivedCount ?? 0} ARRIVED`;
    el.rtMin.textContent = formatSeconds(rt.minResponseTimeSeconds);
    el.rtAvg.textContent = formatSeconds(rt.avgResponseTimeSeconds);
    el.rtMax.textContent = formatSeconds(rt.maxResponseTimeSeconds);
    el.rtDispatchAvg.textContent = formatSeconds(rt.avgDispatchWaitSeconds);
    el.rtResolveAvg.textContent = formatSeconds(rt.avgResolutionTimeSeconds);

    const fleet = analytics.fleetUtilization || {};
    const instantPct = Number(fleet.instantUtilizationPercent ?? 0).toFixed(1);
    const timePct = Number(fleet.avgTimeBasedUtilizationPercent ?? 0).toFixed(1);
    el.utilInstantPill.textContent = `${instantPct}% ACTIVE`;
    el.utilInstant.textContent = `${instantPct}%`;
    el.utilTimeAvg.textContent = `${timePct}%`;

    const topOps = analytics.topOperators || [];
    if (topOps.length === 0) {
      el.topOperatorsList.innerHTML = `<div class="empty-note">No operator activity yet</div>`;
    } else {
      el.topOperatorsList.innerHTML = topOps.slice(0, 6).map((op) => `
        <div class="op-row">
          <span>${padCode("OP-", op.operatorId)} ${escapeHtml(op.fullName || "")}</span>
          <span>${op.completedAssignments}/${op.totalAssignments} • <b>${Number(op.utilizationPercent).toFixed(0)}%</b></span>
        </div>
      `).join("");
    }

    const hourly = analytics.incidentsPerHour || [];
    if (hourly.length === 0) {
      el.hourlyChart.innerHTML = `<div class="empty-note">No incidents recorded yet</div>`;
    } else {
      const maxCount = Math.max(1, ...hourly.map((h) => Number(h.incidentCount || 0)));
      el.hourlyChart.innerHTML = hourly.slice(0, 8).map((h) => {
        const label = (h.hourBucket || "").slice(5, 16); // MM-DD HH:00
        const pct = Math.round((Number(h.incidentCount || 0) / maxCount) * 100);
        return `
          <div class="hour-row" title="${h.hourBucket}: ${h.incidentCount} total (${h.criticalCount} S4-S5, ${h.resolvedCount} resolved)">
            <span>${label}</span>
            <div class="hour-bar-track"><div class="hour-bar-fill" style="width:${pct}%"></div></div>
            <span style="text-align:right;font-weight:700;">${h.incidentCount}</span>
          </div>
        `;
      }).join("");
    }
  }

  function pushEventFeed(type, summary, focusCoords = null) {
    state.wsEventCount += 1;
    el.eventCounterPill.textContent = `${state.wsEventCount} EVENTS`;

    const cls = type === "ASSIGNMENT_CREATED" ? "ev-assign"
      : type === "INCIDENT_UPDATED" ? "ev-inc"
      : type === "OPERATOR_LOCATION" ? "ev-loc"
      : "ev-status";

    const item = document.createElement("div");
    item.className = `event-item ${cls}`;
    item.innerHTML = `
      <div class="event-head">
        <span>${type}</span>
        <span>${new Date().toLocaleTimeString()}</span>
      </div>
      <div class="event-body">${escapeHtml(summary)}</div>
    `;
    if (focusCoords) {
      item.addEventListener("click", () => map.flyTo(focusCoords, 16, { duration: 0.6 }));
    }

    if (el.eventFeed.querySelector(".empty-note")) {
      el.eventFeed.innerHTML = "";
    }
    el.eventFeed.prepend(item);
    while (el.eventFeed.children.length > 35) {
      el.eventFeed.removeChild(el.eventFeed.lastChild);
    }
  }

  // Raw WebSocket Connection with Heartbeat + Exponential Backoff Reconnect
  function connectWebSocket() {
    if (!state.token) return;
    clearTimers();
    state.manualClose = false;

    const wsProtocol = window.location.protocol === "https:" ? "wss:" : "ws:";
    const wsUrl = `${wsProtocol}//${window.location.host}/ws?token=${encodeURIComponent(state.token)}`;

    setWsBadge("connecting", state.reconnectAttempts > 0 ? "RECONNECTING..." : "CONNECTING...");
    const ws = new WebSocket(wsUrl);
    state.ws = ws;

    ws.onopen = () => {
      if (state.ws !== ws) return;
      state.reconnectAttempts = 0;
      setWsBadge("connected", "LIVE CONNECTED");

      // Always hydrate full REST state on connect/reconnect so map is never stale.
      hydrateAll();

      // Send text "ping" every 30s (DispatchWebSocketHandler replies "pong") to beat 5-min idle timeout.
      state.heartbeatTimer = setInterval(() => {
        if (ws.readyState === WebSocket.OPEN) {
          ws.send("ping");
        }
      }, HEARTBEAT_MS);
    };

    ws.onmessage = (evt) => {
      if (evt.data === "pong") return;
      try {
        const envelope = JSON.parse(evt.data);
        handleWsMessage(envelope);
      } catch (err) {
        console.warn("Unparseable WS frame:", evt.data, err);
      }
    };

    ws.onerror = () => {
      // onclose fires immediately after onerror and schedules reconnect.
    };

    ws.onclose = () => {
      if (state.ws !== ws) return;
      clearHeartbeat();
      if (state.manualClose) {
        setWsBadge("disconnected", "DISCONNECTED");
        return;
      }
      scheduleReconnect();
    };
  }

  function scheduleReconnect() {
    state.reconnectAttempts += 1;
    const expDelay = Math.min(MAX_BACKOFF_MS, BASE_BACKOFF_MS * Math.pow(2, state.reconnectAttempts - 1));
    const jitter = Math.floor(Math.random() * 600);
    const delayMs = Math.min(MAX_BACKOFF_MS, expDelay + jitter);
    const delaySec = (delayMs / 1000).toFixed(1);

    setWsBadge("reconnecting", `RECONNECTING (${delaySec}s)`);
    state.reconnectTimer = setTimeout(() => {
      connectWebSocket();
    }, delayMs);
  }

  function clearHeartbeat() {
    if (state.heartbeatTimer) {
      clearInterval(state.heartbeatTimer);
      state.heartbeatTimer = null;
    }
  }

  function clearTimers() {
    clearHeartbeat();
    if (state.reconnectTimer) {
      clearTimeout(state.reconnectTimer);
      state.reconnectTimer = null;
    }
    if (state.analyticsDebounceTimer) {
      clearTimeout(state.analyticsDebounceTimer);
      state.analyticsDebounceTimer = null;
    }
  }

  // Handle Backend WsMessage Envelopes
  function handleWsMessage(envelope) {
    const type = (envelope.type || "").toUpperCase();
    const p = envelope.payload || {};

    switch (type) {
      case "OPERATOR_LOCATION": {
        const opId = p.operatorUserId;
        if (opId == null) return;
        const existing = state.operators.get(opId) || { operatorId: opId, fullName: `Unit ${opId}` };
        const updated = {
          ...existing,
          latitude: p.lat,
          longitude: p.lng,
          status: p.status || existing.status || "AVAILABLE",
        };
        state.operators.set(opId, updated);
        upsertOperatorMarker(updated);
        if (updated.activeIncidentId != null) {
          refreshAssignmentLine(updated.activeIncidentId);
        }
        pushEventFeed(
          type,
          `${padCode("OP-", opId)} (${updated.status}) @ ${Number(p.lat).toFixed(4)}, ${Number(p.lng).toFixed(4)}`,
          [p.lat, p.lng],
        );
        break;
      }

      case "OPERATOR_STATUS": {
        const opId = p.operatorUserId;
        if (opId == null) return;
        const existing = state.operators.get(opId) || { operatorId: opId, fullName: `Unit ${opId}` };
        const updated = {
          ...existing,
          status: p.status || (p.onDuty ? "AVAILABLE" : "OFF_DUTY"),
        };
        if (updated.status !== "BUSY") {
          const prevInc = updated.activeIncidentId;
          updated.activeIncidentId = null;
          if (prevInc != null) refreshAssignmentLine(prevInc);
        }
        state.operators.set(opId, updated);
        upsertOperatorMarker(updated);
        renderLocalCountsFallback();
        scheduleAnalyticsRefresh();
        pushEventFeed(type, `${padCode("OP-", opId)} -> ${updated.status}`,
          updated.latitude != null ? [updated.latitude, updated.longitude] : null);
        break;
      }

      case "ASSIGNMENT_CREATED": {
        const incId = p.incidentId;
        const opId = p.operatorUserId;
        const existingInc = state.incidents.get(incId) || { incidentId: incId };
        const updatedInc = {
          ...existingInc,
          incidentId: incId,
          citizenId: p.citizenUserId,
          latitude: p.lat,
          longitude: p.lng,
          severity: p.severity,
          description: p.description || existingInc.description || "",
          status: "ASSIGNED",
          operatorUserId: opId,
          assignment: { ...(existingInc.assignment || {}), operatorId: opId },
        };
        state.incidents.set(incId, updatedInc);

        if (opId != null) {
          const existingOp = state.operators.get(opId) || { operatorId: opId, fullName: `Unit ${opId}` };
          const updatedOp = { ...existingOp, status: "BUSY", activeIncidentId: incId };
          state.operators.set(opId, updatedOp);
          upsertOperatorMarker(updatedOp);
        }

        upsertIncidentMarker(updatedInc);
        refreshAssignmentLine(incId);
        renderLocalCountsFallback();
        scheduleAnalyticsRefresh();
        pushEventFeed(
          type,
          `${padCode("#", incId, 4)} (S${p.severity}) -> ${padCode("OP-", opId)}`,
          [p.lat, p.lng],
        );
        break;
      }

      case "INCIDENT_UPDATED": {
        const incId = p.incidentId;
        if (incId == null) return;
        const existingInc = state.incidents.get(incId) || { incidentId: incId };
        const newStatus = p.status || existingInc.status || "PENDING";
        const opId = p.operatorUserId ?? existingInc.assignment?.operatorId ?? null;
        const updatedInc = {
          ...existingInc,
          incidentId: incId,
          citizenId: p.citizenUserId ?? existingInc.citizenId,
          latitude: p.lat ?? existingInc.latitude,
          longitude: p.lng ?? existingInc.longitude,
          severity: p.severity ?? existingInc.severity ?? 3,
          status: newStatus,
          operatorUserId: opId,
          assignment: opId != null ? { ...(existingInc.assignment || {}), operatorId: opId } : existingInc.assignment,
        };
        state.incidents.set(incId, updatedInc);
        upsertIncidentMarker(updatedInc);
        refreshAssignmentLine(incId);
        renderLocalCountsFallback();
        scheduleAnalyticsRefresh();
        pushEventFeed(
          type,
          `${padCode("#", incId, 4)} -> ${newStatus} (S${updatedInc.severity})`,
          updatedInc.latitude != null ? [updatedInc.latitude, updatedInc.longitude] : null,
        );
        break;
      }

      default:
        pushEventFeed(type || "UNKNOWN", JSON.stringify(p).slice(0, 120));
    }
  }

  function escapeHtml(str) {
    return String(str)
      .replaceAll("&", "&amp;")
      .replaceAll("<", "&lt;")
      .replaceAll(">", "&gt;")
      .replaceAll('"', "&quot;");
  }

  // UI Boot & Event Wiring
  function showApp() {
    el.loginOverlay.classList.add("hidden");
    el.appShell.classList.remove("hidden");
    if (state.user) {
      el.adminIdentity.textContent = `${state.user.fullName} (${state.user.email})`;
    }
    initMap();
    setTimeout(() => map.invalidateSize(), 50);
    connectWebSocket();
    pollScriptStatus();
  }

  function logout(message = null) {
    state.manualClose = true;
    clearTimers();
    stopScriptPolling();
    if (state.ws) {
      try { state.ws.close(1000, "Admin logout"); } catch (_) { /* ignore */ }
      state.ws = null;
    }
    state.token = null;
    state.user = null;
    sessionStorage.removeItem(TOKEN_STORAGE_KEY);
    sessionStorage.removeItem(USER_STORAGE_KEY);
    el.appShell.classList.add("hidden");
    el.loginOverlay.classList.remove("hidden");
    if (message) {
      el.loginError.textContent = message;
      el.loginError.classList.remove("hidden");
    } else {
      el.loginError.classList.add("hidden");
    }
  }

  el.loginForm.addEventListener("submit", async (e) => {
    e.preventDefault();
    el.loginError.classList.add("hidden");
    el.loginBtn.disabled = true;
    el.loginBtn.textContent = "Authenticating...";
    try {
      const resp = await fetch("/api/auth/login", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          email: el.emailInput.value.trim(),
          password: el.passwordInput.value,
        }),
      });
      const data = await resp.json();
      if (!resp.ok) {
        throw new Error(data.message || `Login failed (${resp.status})`);
      }
      if (data.user?.role !== "ADMIN") {
        throw new Error(`Access denied: role "${data.user?.role}" cannot open Admin Console.`);
      }
      state.token = data.token;
      state.user = data.user;
      sessionStorage.setItem(TOKEN_STORAGE_KEY, data.token);
      sessionStorage.setItem(USER_STORAGE_KEY, JSON.stringify(data.user));
      showApp();
    } catch (err) {
      el.loginError.textContent = err.message;
      el.loginError.classList.remove("hidden");
    } finally {
      el.loginBtn.disabled = false;
      el.loginBtn.textContent = "Sign In & Connect Live";
    }
  });

  el.toggleOperators.addEventListener("change", () => {
    if (el.toggleOperators.checked) operatorLayer.addTo(map);
    else map.removeLayer(operatorLayer);
  });

  el.toggleIncidents.addEventListener("change", () => {
    if (el.toggleIncidents.checked) incidentLayer.addTo(map);
    else map.removeLayer(incidentLayer);
  });

  el.toggleLines.addEventListener("change", () => {
    if (el.toggleLines.checked) linkLayer.addTo(map);
    else map.removeLayer(linkLayer);
  });

  el.toggleResolved.addEventListener("change", () => {
    for (const inc of state.incidents.values()) {
      upsertIncidentMarker(inc);
    }
  });

  el.btnTileMode.addEventListener("click", () => {
    state.darkTiles = !state.darkTiles;
    if (state.darkTiles) {
      map.removeLayer(osmLayer);
      darkLayer.addTo(map);
      el.btnTileMode.textContent = "Dark Map";
    } else {
      map.removeLayer(darkLayer);
      osmLayer.addTo(map);
      el.btnTileMode.textContent = "OSM Map";
    }
  });

  function stopScriptPolling() {
    if (state.scriptPollTimer) {
      clearInterval(state.scriptPollTimer);
      state.scriptPollTimer = null;
    }
  }

  function updateScriptUi(status) {
    const running = Boolean(status && status.running);
    state.scriptRunning = running;
    el.scriptSelect.disabled = running;
    el.btnDispatch.disabled = running;
    el.btnDispatch.textContent = running ? `${status.tier}...` : "Run";
    el.btnStopScript.classList.toggle("hidden", !running);
  }

  async function pollScriptStatus() {
    if (!state.token) return;
    try {
      const status = await apiFetch("/api/admin/scripts/status");
      updateScriptUi(status);

      const logs = status.recentLogs || [];
      if (logs.length > state.scriptLastLogCount) {
        const newLines = logs.slice(state.scriptLastLogCount);
        for (const line of newLines) {
          if (
            line.includes("[1/5]") ||
            line.includes("[2/5]") ||
            line.includes("[3/5]") ||
            line.includes("[4/5]") ||
            line.includes("[5/5]") ||
            line.includes("AVAILABLE!") ||
            line.includes("[ERROR]") ||
            line.includes("[runner]")
          ) {
            pushEventFeed("SCRIPT", line.slice(0, 140));
          }
          // Once DB reset finishes and operators start spawning, clear old markers & re-hydrate cleanly
          if (!state.scriptRefreshedAfterReset && line.includes("[2/5]")) {
            state.scriptRefreshedAfterReset = true;
            hydrateAll();
          }
        }
        state.scriptLastLogCount = logs.length;
      }

      if (status.running && !state.scriptPollTimer) {
        state.scriptPollTimer = setInterval(pollScriptStatus, 2000);
      } else if (!status.running && state.scriptPollTimer) {
        stopScriptPolling();
        if (status.exitCode != null && status.exitCode !== 0 && logs.length > 0) {
          const tail = logs.slice(-2).join(" | ");
          pushEventFeed("SCRIPT_ERROR", `Exit ${status.exitCode}: ${tail.slice(0, 140)}`);
        }
        hydrateAll();
      }
    } catch (_) {
      /* ignore transient poll error */
    }
  }

  el.btnDispatch.addEventListener("click", async () => {
    const selected = el.scriptSelect.value;

    if (selected === "DISPATCH_ONCE") {
      el.btnDispatch.disabled = true;
      try {
        const res = await apiFetch("/api/admin/assign/run", { method: "POST" });
        pushEventFeed(
          "ADMIN_DISPATCH",
          res.assigned
            ? `Assigned ${padCode("#", res.incidentId, 4)} -> ${padCode("OP-", res.operatorId)}`
            : `No match (${res.dispatchStatus})`,
        );
        scheduleAnalyticsRefresh();
      } catch (err) {
        pushEventFeed("DISPATCH_ERROR", err.message);
      } finally {
        el.btnDispatch.disabled = false;
      }
      return;
    }

    el.btnDispatch.disabled = true;
    state.scriptLastLogCount = 0;
    state.scriptRefreshedAfterReset = false;
    try {
      const status = await apiFetch(`/api/admin/scripts/run?tier=${encodeURIComponent(selected)}`, {
        method: "POST",
      });
      updateScriptUi(status);
      pushEventFeed("SCRIPT", `Launching ${selected} load test (PID ${status.pid})...`);
      stopScriptPolling();
      state.scriptPollTimer = setInterval(pollScriptStatus, 2000);
    } catch (err) {
      pushEventFeed("SCRIPT_ERROR", err.message);
      el.btnDispatch.disabled = false;
    }
  });

  el.btnStopScript.addEventListener("click", async () => {
    el.btnStopScript.disabled = true;
    try {
      const status = await apiFetch("/api/admin/scripts/stop", { method: "POST" });
      updateScriptUi(status);
      stopScriptPolling();
      pushEventFeed("SCRIPT", `Stopped ${status.tier || "load test"} script.`);
      hydrateAll();
    } catch (err) {
      pushEventFeed("SCRIPT_ERROR", err.message);
    } finally {
      el.btnStopScript.disabled = false;
    }
  });

  el.btnRefresh.addEventListener("click", () => hydrateAll());
  el.btnLogout.addEventListener("click", () => logout());

  // Auto-resume session if Admin token is already in sessionStorage
  if (state.token && state.user?.role === "ADMIN") {
    showApp();
  }
})();
