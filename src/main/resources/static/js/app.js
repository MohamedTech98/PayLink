(() => {
  const EGYPT_PHONE_RE = /^01\d{9}$/;

  const MOCK_ENDPOINTS = [
    { code: 'ELECTROCO', name: 'ElectroCo (v2)', url: 'http://localhost:8081' },
    { code: 'AQUACO', name: 'AquaCo (SOAP)', url: 'http://localhost:8082' },
    { code: 'TOPUPNET', name: 'TopUpNet (Async)', url: 'http://localhost:8083' },
  ];

  const state = {
    token: localStorage.getItem('paylink_token') || null,
    user: JSON.parse(localStorage.getItem('paylink_user') || 'null'),
    billers: [],
    currentInquiry: null,
    currentView: 'wallet',
    resolvedPayCustomerId: null,
    resolvedTopUpCustomerId: null,
    allPayments: [],
    paymentFilter: 'ALL',
  };

  const $ = (id) => document.getElementById(id);

  function toast(message, isError = false) {
    const el = document.createElement('div');
    el.className = 'toast' + (isError ? ' error' : '');
    el.textContent = message;
    $('toast-container').appendChild(el);
    setTimeout(() => el.remove(), 4500);
  }

  function validateEgyptPhone(phone, errorLabel = 'Mobile phone') {
    const clean = (phone || '').trim();
    if (!EGYPT_PHONE_RE.test(clean)) {
      throw new Error(`${errorLabel} must be 11 digits starting with 01 (e.g. 01012345678)`);
    }
    return clean;
  }

  function bindLivePhoneHint(inputId, hintId) {
    const input = $(inputId);
    const hint = $(hintId);
    if (!input || !hint) return;
    input.addEventListener('input', () => {
      const val = input.value.trim();
      if (!val) {
        hint.className = 'helper-text';
        hint.textContent = 'Format: 11 digits starting with 01 (e.g. 01012345678)';
      } else if (EGYPT_PHONE_RE.test(val)) {
        hint.className = 'helper-text valid';
        hint.textContent = 'Valid 11-digit Egyptian mobile number';
      } else {
        hint.className = 'helper-text invalid';
        hint.textContent = `Entered ${val.length}/11 digits — must start with 01 and contain digits only`;
      }
    });
  }

  function openModal({ title, description, label, placeholder, defaultValue = '' }) {
    return new Promise((resolve) => {
      const overlay = $('modal-overlay');
      const input = $('modal-input');
      $('modal-title').textContent = title;
      $('modal-desc').textContent = description || '';
      $('modal-input-label').textContent = label || 'Reason / Note';
      input.placeholder = placeholder || 'Enter details...';
      input.value = defaultValue;
      overlay.classList.remove('hidden');
      setTimeout(() => input.focus(), 30);

      const cleanup = (val) => {
        overlay.classList.add('hidden');
        $('modal-confirm-btn').onclick = null;
        $('modal-cancel-btn').onclick = null;
        $('modal-close-btn').onclick = null;
        resolve(val);
      };

      $('modal-confirm-btn').onclick = () => {
        const trimmed = input.value.trim();
        if (!trimmed) {
          toast('Please enter a reason or note', true);
          return;
        }
        cleanup(trimmed);
      };
      $('modal-cancel-btn').onclick = () => cleanup(null);
      $('modal-close-btn').onclick = () => cleanup(null);
    });
  }

  async function api(path, options = {}) {
    const headers = Object.assign({ 'Content-Type': 'application/json' }, options.headers || {});
    if (state.token) {
      headers['Authorization'] = 'Bearer ' + state.token;
    }
    const resp = await fetch(path, Object.assign({}, options, { headers }));
    const text = await resp.text();
    let data = null;
    try {
      data = text ? JSON.parse(text) : null;
    } catch {
      data = text;
    }
    if (!resp.ok) {
      const detailText = (data && Array.isArray(data.details) && data.details.length)
        ? data.details.join(' · ')
        : null;
      const msg = detailText
        || (data && (data.message || data.code || data.reasonCode || data.errorCode))
        || ('HTTP ' + resp.status);
      throw new Error(msg);
    }
    return { data, headers: resp.headers, status: resp.status };
  }

  function statusBadge(status) {
    const s = String(status || '').toUpperCase();
    if (['COMPLETED', 'ACTIVE', 'SENT', 'APPROVED', 'VERIFIED', 'NORMAL'].includes(s)) {
      return `<span class="badge badge-ok">${s}</span>`;
    }
    if (['SENT_TO_BILLER', 'UNKNOWN', 'PENDING', 'RETRYING', 'BASIC', 'TIMEOUT'].includes(s)) {
      return `<span class="badge badge-warn">${s}</span>`;
    }
    if (['FAILED', 'REJECTED', 'BLOCKED', 'UNDELIVERED', 'INACTIVE', 'REFUNDED', 'REJECT'].includes(s)) {
      return `<span class="badge badge-err">${s}</span>`;
    }
    return `<span class="badge badge-info">${s}</span>`;
  }

  function formatTime(iso) {
    if (!iso) return '—';
    return new Date(iso).toLocaleString(undefined, {
      month: 'short', day: 'numeric', hour: '2-digit', minute: '2-digit', second: '2-digit',
    });
  }

  function friendlyFieldLabel(field) {
    const map = {
      meterNumber: 'Electricity Meter Number',
      accountNumber: 'Water Account Number',
      mobileNumber: 'Egyptian Mobile Number (01XXXXXXXXX)',
    };
    return map[field] || field;
  }

  function saveAuth(authResp) {
    state.token = authResp.token;
    state.user = authResp.user;
    localStorage.setItem('paylink_token', state.token);
    localStorage.setItem('paylink_user', JSON.stringify(state.user));
  }

  function clearAuth() {
    state.token = null;
    state.user = null;
    state.currentInquiry = null;
    localStorage.removeItem('paylink_token');
    localStorage.removeItem('paylink_user');
  }

  function navItemsForRole(role) {
    const r = (role || '').toUpperCase();
    const items = [
      { id: 'wallet', label: 'Wallet & Ledger', title: 'Wallet & Ledger', subtitle: 'Available/held balances, card top-ups, and immutable ledger history' },
      { id: 'pay', label: 'Pay a Bill', title: 'Pay a Bill', subtitle: 'Select a biller, preview live fees, and submit an idempotent payment' },
      { id: 'payments', label: 'Payments & Refunds', title: 'Payments & Refunds', subtitle: 'Track outcomes, auto-released holds, and support refund requests' },
      { id: 'notifications', label: 'Notifications', title: 'Notification Inbox', subtitle: 'Async RabbitMQ SMS, Push, and Email receipts & DLQ attempts' },
    ];
    if (r === 'SUPPORT' || r === 'ADMIN') {
      items.push(
        { id: 'support', label: 'Support Console', title: 'Support Console', subtitle: 'Inspect full payment audit timelines, block/unblock users, and decide refunds' },
        { id: 'reconciliation', label: 'Reconciliation', title: 'Settlement Reconciliation', subtitle: 'Match internal payments against biller CSVs and review discrepancies' }
      );
    }
    if (r === 'ADMIN') {
      items.push({ id: 'admin', label: 'Admin Dashboard', title: 'Admin & Fault Lab', subtitle: 'Daily totals, biller outage/mock labs, promotions, live config, and audit log' });
    }
    return items;
  }

  function renderNav() {
    const items = navItemsForRole(state.user.role);
    const nav = $('sidebar-nav');
    nav.innerHTML = '';
    items.forEach((item) => {
      const btn = document.createElement('button');
      btn.type = 'button';
      btn.className = 'nav-item' + (state.currentView === item.id ? ' active' : '');
      btn.textContent = item.label;
      btn.addEventListener('click', () => switchView(item.id));
      nav.appendChild(btn);
    });
  }

  async function refreshTopbarBalance() {
    try {
      const { data } = await api(`/api/v1/wallets/${state.user.userId}`);
      $('topbar-balance-pill').classList.remove('hidden');
      $('topbar-balance-val').textContent = `${Number(data.availableBalance).toFixed(2)} ${data.currency}`;
    } catch {
      $('topbar-balance-pill').classList.add('hidden');
    }
  }

  async function switchView(viewId) {
    const items = navItemsForRole(state.user.role);
    const found = items.find((x) => x.id === viewId) || items[0];
    state.currentView = found.id;
    $('page-title').textContent = found.title;
    $('page-subtitle').textContent = found.subtitle;
    document.querySelectorAll('.view-panel').forEach((p) => p.classList.add('hidden'));
    $('view-' + found.id).classList.remove('hidden');
    renderNav();
    await loadCurrentView();
  }

  async function loadCurrentView() {
    try {
      await refreshTopbarBalance();
      switch (state.currentView) {
        case 'wallet': await loadWalletView(); break;
        case 'pay': await loadPayView(); break;
        case 'payments': await loadPaymentsView(); break;
        case 'notifications': await loadNotificationsView(); break;
        case 'support': await loadSupportView(); break;
        case 'reconciliation': await loadReconView(); break;
        case 'admin': await loadAdminView(); break;
      }
    } catch (err) {
      toast(err.message, true);
    }
  }

  async function enterApp() {
    $('auth-screen').classList.add('hidden');
    $('app-shell').classList.remove('hidden');
    $('sidebar-role-badge').textContent = state.user.role;
    $('user-name').textContent = state.user.fullName;
    $('user-meta').textContent = `${state.user.phone} · ${state.user.verificationLevel || 'BASIC'}`;

    const isAgent = state.user.role === 'AGENT';
    $('agent-topup-target-wrap').classList.toggle('hidden', !isAgent);
    $('agent-pay-customer-wrap').classList.toggle('hidden', !isAgent);
    $('topup-source-wrap').classList.toggle('hidden', !isAgent);
    $('topup-source').value = isAgent ? 'AGENT_CASH' : 'SIMULATED_CARD';

    const today = new Date().toISOString().slice(0, 10);
    $('recon-date').value = today;
    $('admin-totals-date').value = today;
    $('promo-start').value = today;
    $('promo-end').value = today;

    await switchView('wallet');
  }

  async function loadWalletView() {
    const uid = state.user.userId;
    const [{ data: bal }, { data: ledger }, { data: profile }] = await Promise.all([
      api(`/api/v1/wallets/${uid}`),
      api(`/api/v1/wallets/${uid}/ledger`),
      api('/api/v1/auth/me'),
    ]);
    state.user = profile;
    localStorage.setItem('paylink_user', JSON.stringify(profile));
    $('user-meta').textContent = `${profile.phone} · ${profile.verificationLevel || 'BASIC'}`;
    $('wallet-available').textContent = `${Number(bal.availableBalance).toFixed(2)} ${bal.currency}`;
    $('wallet-held').textContent = `${Number(bal.heldBalance).toFixed(2)} ${bal.currency}`;
    $('topbar-balance-val').textContent = `${Number(bal.availableBalance).toFixed(2)} ${bal.currency}`;
    $('wallet-verification').textContent = profile.verificationLevel || 'BASIC';
    $('wallet-daily-limit-hint').textContent = profile.verificationLevel === 'VERIFIED'
      ? 'Daily Limit: 30,000.00 EGP / Cairo day'
      : 'Daily Limit: 5,000.00 EGP / Cairo day';
    $('wallet-account-status').innerHTML = statusBadge(profile.accountStatus);
    $('wallet-id-hint').textContent = `Wallet ID: ${bal.walletId.slice(0, 8)}...`;

    const tbody = $('wallet-ledger-body');
    tbody.innerHTML = ledger.length === 0
      ? '<tr><td colspan="4" class="muted">No ledger movements yet. Top up or pay a bill to create an entry.</td></tr>'
      : ledger.slice().reverse().map((e) => {
          const isCredit = e.direction === 'CREDIT';
          return `
            <tr>
              <td>${formatTime(e.createdAt)}</td>
              <td><strong>${e.movementType}</strong></td>
              <td><span class="badge badge-info">${e.bucket}</span></td>
              <td class="${isCredit ? 'amt-credit' : 'amt-debit'}">
                ${isCredit ? '+' : '-'}${Number(e.amount).toFixed(2)} EGP
              </td>
            </tr>`;
        }).join('');
  }

  function renderBillerCards() {
    const selected = $('pay-biller').value;
    const grid = $('biller-cards-grid');
    grid.innerHTML = state.billers.map((b) => {
      const feeHint = b.code === 'TOPUPNET' ? '1.5% (min 1.00 EGP)' : 'Fixed 2.50 EGP';
      return `
        <button type="button" class="biller-card ${b.code === selected ? 'selected' : ''}" data-biller="${b.code}">
          <div class="biller-card-title">${b.name}</div>
          <div class="biller-card-sub">${b.protocol} · ${feeHint}</div>
        </button>`;
    }).join('');
    grid.querySelectorAll('.biller-card').forEach((card) => {
      card.addEventListener('click', () => {
        $('pay-biller').value = card.dataset.biller;
        populateServicesForBiller();
        renderBillerCards();
      });
    });
  }

  async function loadPayView() {
    const { data: billers } = await api('/api/catalog/billers');
    state.billers = billers;
    const billerSel = $('pay-biller');
    const prevBiller = billerSel.value;
    billerSel.innerHTML = billers.map((b) => `<option value="${b.code}">${b.name} (${b.protocol})</option>`).join('');
    if (prevBiller && billers.some((b) => b.code === prevBiller)) {
      billerSel.value = prevBiller;
    }
    populateServicesForBiller();
    renderBillerCards();
    if (!$('pay-idempotency-key').value) {
      $('pay-idempotency-key').value = 'web-' + crypto.randomUUID().slice(0, 12);
    }
  }

  function populateServicesForBiller() {
    const code = $('pay-biller').value;
    const biller = state.billers.find((b) => b.code === code);
    const serviceSel = $('pay-service');
    const services = biller ? biller.services : [];
    serviceSel.innerHTML = services.map((s) => `<option value="${s.code}">${s.name} (${s.minimumAmount}-${s.maximumAmount} EGP)</option>`).join('');
    renderServiceInputs();
  }

  function renderServiceInputs() {
    const bCode = $('pay-biller').value;
    const sCode = $('pay-service').value;
    const biller = state.billers.find((b) => b.code === bCode);
    const service = biller && biller.services.find((s) => s.code === sCode);
    const container = $('pay-dynamic-inputs');
    container.innerHTML = '';
    if (!service) return;
    service.requiredInputFields.forEach((field) => {
      const div = document.createElement('div');
      div.className = 'field';
      const defaultVal = field === 'meterNumber' ? 'MTR-1001'
        : field === 'accountNumber' ? 'WTR-2002'
        : (state.user && state.user.phone) || '01012345678';
      const extraAttrs = field === 'mobileNumber'
        ? 'inputmode="numeric" maxlength="11" pattern="^01[0-9]{9}$"'
        : '';
      div.innerHTML = `<label>${friendlyFieldLabel(field)}</label>
        <input type="text" data-input-key="${field}" value="${defaultVal}" ${extraAttrs} required />`;
      container.appendChild(div);
    });
    const isMobile = service.serviceType === 'MOBILE';
    $('pay-requested-amount-wrap').classList.toggle('hidden', !isMobile);
  }

  function renderPaymentsTable() {
    const filtered = state.paymentFilter === 'ALL'
      ? state.allPayments
      : state.allPayments.filter((p) => p.status === state.paymentFilter);

    $('payments-table-body').innerHTML = filtered.length === 0
      ? '<tr><td colspan="9" class="muted">No matching payments found.</td></tr>'
      : filtered.map((p) => `
          <tr>
            <td><code>${p.paymentReference}</code></td>
            <td><strong>${p.billerCode}</strong> · ${p.serviceCode}</td>
            <td>${Number(p.billAmount).toFixed(2)}</td>
            <td>${Number(p.feeAmount).toFixed(2)}</td>
            <td><strong>${Number(p.totalAmount).toFixed(2)} EGP</strong></td>
            <td>${statusBadge(p.status)}</td>
            <td>${p.failureReason || (p.status === 'REFUNDED' ? 'Hold auto-released' : '—')}</td>
            <td>${formatTime(p.createdAt)}</td>
            <td>${p.status === 'COMPLETED'
              ? `<button class="btn btn-outline btn-sm" onclick="window.__reqRefund('${p.paymentId}', '${p.paymentReference}')">Request Refund</button>`
              : '—'}</td>
          </tr>`).join('');
  }

  async function loadPaymentsView() {
    const [{ data: payments }, { data: refunds }] = await Promise.all([
      api('/api/payments'),
      api('/api/payments/refund-requests'),
    ]);
    state.allPayments = payments;
    renderPaymentsTable();

    $('customer-refunds-body').innerHTML = refunds.length === 0
      ? '<tr><td colspan="6" class="muted">No refund requests submitted yet.</td></tr>'
      : refunds.map((r) => `
          <tr>
            <td><code>${r.refundId.slice(0, 8)}</code></td>
            <td><code>${r.paymentId.slice(0, 8)}</code></td>
            <td><strong>${Number(r.amount).toFixed(2)} EGP</strong></td>
            <td>${r.reason}</td>
            <td>${statusBadge(r.status)}</td>
            <td>${formatTime(r.createdAt)}</td>
          </tr>`).join('');
  }

  window.__reqRefund = async (paymentId, paymentRef) => {
    const reason = await openModal({
      title: `Request Refund (${paymentRef})`,
      description: 'Support will review your request and credit the total back to your wallet if approved.',
      label: 'Refund Reason',
      placeholder: 'e.g. Duplicate payment or wrong meter number',
      defaultValue: 'Wrong meter reference / duplicate bill',
    });
    if (!reason) return;
    try {
      await api(`/api/payments/${paymentId}/refund-requests`, {
        method: 'POST',
        body: JSON.stringify({ reason }),
      });
      toast('Refund request submitted for Support review');
      await loadPaymentsView();
    } catch (err) {
      toast(err.message, true);
    }
  };

  async function loadNotificationsView() {
    const { data } = await api('/api/notifications/me');
    $('notifications-body').innerHTML = data.length === 0
      ? '<tr><td colspan="7" class="muted">No notifications yet. Pay or fail a bill to trigger RabbitMQ SMS/Push delivery.</td></tr>'
      : data.map((n) => `
          <tr>
            <td>${formatTime(n.createdAt)}</td>
            <td><strong>${n.eventType || '—'}</strong></td>
            <td><span class="badge badge-info">${n.channel}</span></td>
            <td>${n.recipient || '—'}</td>
            <td>${statusBadge(n.status)}</td>
            <td>${n.retryCount}</td>
            <td>${n.message}</td>
          </tr>`).join('');
  }

  async function loadSupportView() {
    const [{ data: users }, { data: refunds }, { data: payments }] = await Promise.all([
      api('/api/v1/accounts'),
      api('/api/payments/refund-requests'),
      api('/api/payments'),
    ]);

    const recentWrap = $('support-recent-refs');
    const recent = payments.slice(0, 5);
    recentWrap.innerHTML = recent.length
      ? '<span class="helper-text" style="align-self:center;">Quick inspect:</span>'
        + recent.map((p) => `<button type="button" class="chip-btn" onclick="window.__inspectRef('${p.paymentReference}')">${p.paymentReference} (${p.status})</button>`).join('')
      : '';

    $('support-users-body').innerHTML = users.map((u) => `
      <tr>
        <td>${u.fullName}</td>
        <td><code>${u.phone}</code></td>
        <td>${u.role}</td>
        <td>${u.verificationLevel || '—'}</td>
        <td>${statusBadge(u.accountStatus)}</td>
        <td>
          ${u.accountStatus === 'ACTIVE'
            ? `<button class="btn btn-danger btn-sm" onclick="window.__blockUser('${u.userId}', '${u.fullName}')">Block</button>`
            : `<button class="btn btn-primary btn-sm" onclick="window.__unblockUser('${u.userId}', '${u.fullName}')">Unblock</button>`}
        </td>
      </tr>`).join('');

    $('support-refunds-body').innerHTML = refunds.length === 0
      ? '<tr><td colspan="5" class="muted">No refund requests.</td></tr>'
      : refunds.map((r) => `
          <tr>
            <td><code>${r.paymentId.slice(0, 8)}</code></td>
            <td><strong>${Number(r.amount).toFixed(2)} EGP</strong></td>
            <td>${r.reason}</td>
            <td>${statusBadge(r.status)}</td>
            <td>
              ${r.status === 'PENDING'
                ? `<div class="inline-row">
                     <button class="btn btn-primary btn-sm" onclick="window.__approveRefund('${r.refundId}')">Approve</button>
                     <button class="btn btn-danger btn-sm" onclick="window.__rejectRefund('${r.refundId}')">Reject</button>
                   </div>`
                : 'Finalized'}
            </td>
          </tr>`).join('');
  }

  window.__inspectRef = (ref) => {
    $('support-search-ref').value = ref;
    $('support-search-form').dispatchEvent(new Event('submit'));
  };

  window.__blockUser = async (uid, name) => {
    const reason = await openModal({
      title: `Block Account (${name})`,
      description: 'Blocked users cannot submit new payments until unblocked by Support.',
      label: 'Block Reason',
      placeholder: 'e.g. Fraud review requested',
      defaultValue: 'Manual fraud check hold',
    });
    if (!reason) return;
    try {
      await api(`/api/v1/accounts/${uid}/block`, { method: 'PATCH', body: JSON.stringify({ reason }) });
      toast(`${name} blocked`);
      await loadSupportView();
    } catch (e) { toast(e.message, true); }
  };

  window.__unblockUser = async (uid, name) => {
    const reason = await openModal({
      title: `Unblock Account (${name})`,
      description: 'Restores ACTIVE payment access for this user.',
      label: 'Clearance Reason',
      placeholder: 'e.g. Identity verified',
      defaultValue: 'Support verification cleared',
    });
    if (!reason) return;
    try {
      await api(`/api/v1/accounts/${uid}/unblock`, { method: 'PATCH', body: JSON.stringify({ reason }) });
      toast(`${name} unblocked`);
      await loadSupportView();
    } catch (e) { toast(e.message, true); }
  };

  window.__approveRefund = async (rid) => {
    try {
      await api(`/api/support/refund-requests/${rid}/approve`, {
        method: 'POST',
        body: JSON.stringify({ reason: 'Approved by Support' }),
      });
      toast('Refund approved & customer wallet credited!');
      await loadSupportView();
    } catch (e) { toast(e.message, true); }
  };

  window.__rejectRefund = async (rid) => {
    const reason = await openModal({
      title: 'Reject Refund Request',
      description: 'A mandatory rejection reason is recorded in the audit log and sent to the customer.',
      label: 'Rejection Reason',
      placeholder: 'e.g. Utility bill already settled at biller',
    });
    if (!reason) return;
    try {
      await api(`/api/support/refund-requests/${rid}/reject`, {
        method: 'POST',
        body: JSON.stringify({ reason }),
      });
      toast('Refund rejected');
      await loadSupportView();
    } catch (e) { toast(e.message, true); }
  };

  async function loadReconView() {
    const [{ data: reports }, { data: diffs }, { data: unresolved }] = await Promise.all([
      api('/api/support/reconciliation/reports'),
      api('/api/support/reconciliation/differences'),
      api('/api/support/reconciliation/unresolved'),
    ]);
    $('recon-unresolved-body').innerHTML = unresolved.length === 0
      ? '<tr><td colspan="4" class="muted">No unresolved UNKNOWN payments.</td></tr>'
      : unresolved.map((u) => `
          <tr>
            <td><code>${u.paymentReference}</code></td>
            <td>${u.billerCode}</td>
            <td>${Number(u.totalAmount).toFixed(2)} EGP</td>
            <td>${u.ageMinutes} min</td>
          </tr>`).join('');

    $('recon-reports-body').innerHTML = reports.length === 0
      ? '<tr><td colspan="7" class="muted">No settlement reports yet. Load a sample CSV and run reconciliation.</td></tr>'
      : reports.map((r) => `
          <tr>
            <td>${r.fileDate}</td>
            <td><strong>${r.billerCode}</strong></td>
            <td>${r.fileName}</td>
            <td>${r.matchedCount}</td>
            <td>${r.resolvedCount}</td>
            <td>${r.flaggedCount}</td>
            <td>${r.unresolvedCount}</td>
          </tr>`).join('');

    $('recon-diff-body').innerHTML = diffs.length === 0
      ? '<tr><td colspan="7" class="muted">No discrepancies flagged.</td></tr>'
      : diffs.map((d) => `
          <tr>
            <td><code>${d.paymentReference || '—'}</code></td>
            <td><span class="badge badge-warn">${d.differenceType}</span></td>
            <td>${d.paylinkStatus || '—'} (${d.paylinkAmount ?? '—'})</td>
            <td>${d.fileStatus || '—'} (${d.fileAmount ?? '—'})</td>
            <td>${d.details}</td>
            <td>${d.reviewed ? statusBadge('APPROVED') : statusBadge('PENDING')}</td>
            <td>${!d.reviewed
              ? `<button class="btn btn-outline btn-sm" onclick="window.__reviewDiff('${d.differenceId}')">Review</button>`
              : (d.reviewNote || 'Reviewed')}</td>
          </tr>`).join('');
  }

  window.__reviewDiff = async (did) => {
    const note = await openModal({
      title: 'Mark Discrepancy Reviewed',
      description: 'Document the resolution note from support/finance.',
      label: 'Investigation Note',
      placeholder: 'e.g. Verified with biller portal; amount adjusted',
      defaultValue: 'Verified against biller settlement log',
    });
    if (!note) return;
    try {
      await api(`/api/support/reconciliation/differences/${did}/review`, {
        method: 'PATCH',
        body: JSON.stringify({ note }),
      });
      toast('Discrepancy marked as reviewed');
      await loadReconView();
    } catch (e) { toast(e.message, true); }
  };

  async function loadMockBillerStatus() {
    const grid = $('admin-biller-mocks');
    try {
      const results = await Promise.all(MOCK_ENDPOINTS.map(async (m) => {
        const res = await fetch(`${m.url}/mock/status`);
        const st = await res.json();
        return Object.assign({}, m, st, { reachable: true });
      }));
      grid.innerHTML = results.map((m) => `
        <div class="mock-card">
          <div class="mock-card-head">
            <strong>${m.name}</strong>
            ${statusBadge(m.fault_mode)}
          </div>
          <div class="chip-row">
            <button type="button" class="chip-btn ${m.fault_mode === 'normal' ? 'active' : ''}"
              onclick="window.__setMockFault('${m.url}', '${m.code}', 'normal')">Normal</button>
            <button type="button" class="chip-btn ${m.fault_mode === 'reject' ? 'active' : ''}"
              onclick="window.__setMockFault('${m.url}', '${m.code}', 'reject')">Reject (Fail &amp; Refund)</button>
            <button type="button" class="chip-btn ${m.fault_mode === 'timeout' ? 'active' : ''}"
              onclick="window.__setMockFault('${m.url}', '${m.code}', 'timeout')">Timeout (Unknown)</button>
          </div>
        </div>`).join('');
    } catch {
      grid.innerHTML = '<div class="helper-text">Mock biller admin endpoints are only reachable when running locally on ports 8081–8083.</div>';
    }
  }

  window.__setMockFault = async (url, code, mode) => {
    try {
      await fetch(`${url}/mock/fault`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ fault_mode: mode }),
      });
      toast(`${code} mock set to ${mode.toUpperCase()}`);
      await loadMockBillerStatus();
    } catch {
      toast(`Could not reach ${code} mock at ${url}`, true);
    }
  };

  async function loadAdminView() {
    await Promise.all([loadDailyTotals(), loadMockBillerStatus()]);
    const [{ data: billers }, { data: faults }, { data: configs }, { data: users }, { data: audits }, { data: promos }] = await Promise.all([
      api('/api/admin/catalog/billers'),
      api('/api/admin/notifications/provider-fault'),
      api('/api/admin/config'),
      api('/api/v1/accounts?role=CUSTOMER'),
      api('/api/admin/audit-logs'),
      api('/api/admin/fees/promotions'),
    ]);

    $('admin-billers-body').innerHTML = billers.map((b) => `
      <tr>
        <td><strong>${b.code}</strong></td>
        <td>${b.name}</td>
        <td>${b.protocol}</td>
        <td>${statusBadge(b.active ? 'ACTIVE' : 'INACTIVE')}</td>
        <td>
          <button class="btn btn-outline btn-sm" onclick="window.__toggleBiller('${b.code}', ${!b.active})">
            ${b.active ? 'Disable' : 'Enable'}
          </button>
        </td>
      </tr>`).join('');

    $('admin-fault-controls').innerHTML = Object.entries(faults).map(([ch, down]) => `
      <button type="button" class="btn btn-sm ${down ? 'btn-danger' : 'btn-outline'}"
        onclick="window.__toggleFault('${ch}', ${!down})">
        ${ch}: ${down ? 'DOWN (Click to Restore)' : 'UP (Simulate Outage)'}
      </button>`).join('');

    $('admin-promos-list').innerHTML = promos.length === 0
      ? '<div class="helper-text">No promotions configured yet.</div>'
      : `<div class="chip-row">${promos.map((p) => `<span class="badge ${p.active ? 'badge-ok' : 'badge-err'}">${p.promotionCode} (${p.billerCode})</span>`).join('')}</div>`;

    $('admin-config-body').innerHTML = configs.map((c) => `
      <tr>
        <td><code>${c.key}</code></td>
        <td><input id="cfg-${c.key}" type="text" value="${c.value}" /></td>
        <td><button class="btn btn-outline btn-sm" onclick="window.__saveConfig('${c.key}')">Save</button></td>
      </tr>`).join('');

    $('admin-verify-body').innerHTML = users.map((u) => `
      <tr>
        <td>${u.fullName}</td>
        <td><code>${u.phone}</code></td>
        <td>${statusBadge(u.verificationLevel)}</td>
        <td>${u.verificationLevel !== 'VERIFIED'
          ? `<button class="btn btn-primary btn-sm" onclick="window.__verifyUser('${u.userId}')">Upgrade to VERIFIED</button>`
          : 'Verified (30k/day)'}</td>
      </tr>`).join('');

    $('admin-audit-body').innerHTML = audits.slice(0, 40).map((a) => `
      <tr>
        <td>${formatTime(a.createdAt)}</td>
        <td><strong>${a.action}</strong></td>
        <td>${a.entityType}</td>
        <td><code>${a.actorId ? a.actorId.slice(0, 8) : 'SYSTEM'}</code></td>
        <td>${a.reason || '—'}</td>
      </tr>`).join('');
  }

  async function loadDailyTotals() {
    const dateVal = $('admin-totals-date').value;
    const { data: rep } = await api(`/api/admin/daily-totals${dateVal ? '?date=' + dateVal : ''}`);
    $('admin-totals-kpis').innerHTML = `
      <div class="kpi-card"><div class="kpi-label">Completed Payments</div><div class="kpi-value">${rep.totalPayments}</div></div>
      <div class="kpi-card"><div class="kpi-label">Bill Volume</div><div class="kpi-value">${Number(rep.totalAmount).toFixed(2)} EGP</div></div>
      <div class="kpi-card"><div class="kpi-label">Fees Earned</div><div class="kpi-value">${Number(rep.totalFeesEarned).toFixed(2)} EGP</div></div>
      <div class="kpi-card"><div class="kpi-label">Commissions Paid</div><div class="kpi-value">${Number(rep.totalCommissionsPaid).toFixed(2)} EGP</div></div>
      <div class="kpi-card"><div class="kpi-label">Failed / Rejected</div><div class="kpi-value-sm">${rep.totalFailed} Failed · ${rep.totalRejected} Rejected</div></div>`;

    $('admin-biller-totals-body').innerHTML = rep.byBiller.map((b) => `
      <tr>
        <td><strong>${b.billerCode}</strong></td>
        <td>${b.completedPayments}</td>
        <td>${Number(b.totalAmount).toFixed(2)} EGP</td>
        <td>${Number(b.feesEarned).toFixed(2)} EGP</td>
        <td>${Number(b.commissionsPaid).toFixed(2)} EGP</td>
        <td>${b.failedPayments}</td>
        <td>${b.rejectedPayments}</td>
      </tr>`).join('');
  }

  window.__toggleBiller = async (code, active) => {
    try {
      await api(`/api/admin/catalog/billers/${code}/status?active=${active}`, { method: 'PATCH' });
      toast(`${code} is now ${active ? 'ACTIVE' : 'DISABLED'}`);
      await loadAdminView();
    } catch (e) { toast(e.message, true); }
  };

  window.__toggleFault = async (channel, down) => {
    try {
      await api('/api/admin/notifications/provider-fault', {
        method: 'POST',
        body: JSON.stringify({ channel, down }),
      });
      toast(`${channel} provider marked ${down ? 'DOWN (outage simulated)' : 'UP'}`);
      await loadAdminView();
    } catch (e) { toast(e.message, true); }
  };

  window.__saveConfig = async (key) => {
    const val = document.getElementById(`cfg-${key}`).value.trim();
    try {
      await api(`/api/admin/config/${key}`, {
        method: 'PUT',
        body: JSON.stringify({ value: val, reason: 'Admin Portal live update' }),
      });
      toast(`Saved ${key} = ${val}`);
    } catch (e) { toast(e.message, true); }
  };

  window.__verifyUser = async (uid) => {
    try {
      await api(`/api/v1/accounts/${uid}/verify`, { method: 'PATCH' });
      toast('Customer upgraded to VERIFIED (30,000 EGP/day limit)');
      await loadAdminView();
    } catch (e) { toast(e.message, true); }
  };

  // Event Bindings
  bindLivePhoneHint('login-phone', 'login-phone-hint');
  bindLivePhoneHint('reg-phone', 'reg-phone-hint');

  document.querySelectorAll('.topup-preset').forEach((btn) => {
    btn.addEventListener('click', () => {
      $('topup-amount').value = Number(btn.dataset.amount).toFixed(2);
    });
  });

  document.querySelectorAll('#payment-status-filters .chip-btn').forEach((btn) => {
    btn.addEventListener('click', () => {
      document.querySelectorAll('#payment-status-filters .chip-btn').forEach((b) => b.classList.remove('active'));
      btn.classList.add('active');
      state.paymentFilter = btn.dataset.status;
      renderPaymentsTable();
    });
  });

  $('tab-btn-login').addEventListener('click', () => {
    $('tab-btn-login').classList.add('active');
    $('tab-btn-register').classList.remove('active');
    $('login-form').classList.remove('hidden');
    $('register-form').classList.add('hidden');
  });

  $('tab-btn-register').addEventListener('click', () => {
    $('tab-btn-register').classList.add('active');
    $('tab-btn-login').classList.remove('active');
    $('register-form').classList.remove('hidden');
    $('login-form').classList.add('hidden');
  });

  document.querySelectorAll('.demo-card-btn').forEach((btn) => {
    btn.addEventListener('click', () => {
      $('login-phone').value = btn.dataset.phone;
      $('login-phone').dispatchEvent(new Event('input'));
      $('login-password').value = 'PayLink@2026';
      $('login-form').dispatchEvent(new Event('submit'));
    });
  });

  $('login-form').addEventListener('submit', async (e) => {
    e.preventDefault();
    try {
      const phone = validateEgyptPhone($('login-phone').value, 'Mobile number');
      const { data } = await api('/api/v1/auth/login', {
        method: 'POST',
        body: JSON.stringify({ phone, password: $('login-password').value }),
      });
      saveAuth(data);
      toast(`Signed in as ${data.user.fullName} (${data.user.role})`);
      await enterApp();
    } catch (err) { toast(err.message, true); }
  });

  $('register-form').addEventListener('submit', async (e) => {
    e.preventDefault();
    try {
      const phone = validateEgyptPhone($('reg-phone').value, 'Mobile number');
      const email = $('reg-email').value.trim() || null;
      const { data } = await api('/api/v1/auth/register', {
        method: 'POST',
        body: JSON.stringify({
          fullName: $('reg-name').value.trim(),
          phone,
          email,
          password: $('reg-password').value,
        }),
      });
      saveAuth(data);
      toast('Account & EGP wallet created!');
      await enterApp();
    } catch (err) { toast(err.message, true); }
  });

  $('logout-btn').addEventListener('click', () => {
    clearAuth();
    $('app-shell').classList.add('hidden');
    $('auth-screen').classList.remove('hidden');
  });

  $('refresh-view-btn').addEventListener('click', loadCurrentView);

  $('lookup-topup-customer-btn').addEventListener('click', async () => {
    try {
      const phone = validateEgyptPhone($('topup-target-phone').value, 'Customer mobile');
      const { data } = await api(`/api/v1/accounts?phone=${encodeURIComponent(phone)}`);
      state.resolvedTopUpCustomerId = data[0].userId;
      $('topup-customer-resolved').textContent = `Target: ${data[0].fullName} (${data[0].verificationLevel})`;
    } catch (e) { toast(e.message, true); }
  });

  $('lookup-pay-customer-btn').addEventListener('click', async () => {
    try {
      const phone = validateEgyptPhone($('pay-customer-phone').value, 'Customer mobile');
      const { data } = await api(`/api/v1/accounts?phone=${encodeURIComponent(phone)}`);
      state.resolvedPayCustomerId = data[0].userId;
      $('pay-customer-resolved').textContent = `Selected customer: ${data[0].fullName} (${data[0].verificationLevel})`;
    } catch (e) { toast(e.message, true); }
  });

  $('topup-form').addEventListener('submit', async (e) => {
    e.preventDefault();
    try {
      const source = $('topup-source').value;
      const targetId = (state.user.role === 'AGENT' && source === 'AGENT_CASH' && state.resolvedTopUpCustomerId)
        ? state.resolvedTopUpCustomerId : state.user.userId;
      const autoRef = `CARD-${new Date().toISOString().slice(0, 10).replace(/-/g, '')}-${Math.floor(1000 + Math.random() * 9000)}`;
      await api(`/api/v1/wallets/${targetId}/top-up`, {
        method: 'POST',
        body: JSON.stringify({
          amount: Number($('topup-amount').value),
          source,
          externalReference: $('topup-ref').value.trim() || autoRef,
        }),
      });
      $('topup-ref').value = '';
      toast('Wallet credited successfully!');
      await loadWalletView();
    } catch (err) { toast(err.message, true); }
  });

  $('pay-biller').addEventListener('change', () => {
    populateServicesForBiller();
    renderBillerCards();
  });
  $('pay-service').addEventListener('change', renderServiceInputs);
  $('regen-idem-btn').addEventListener('click', () => {
    $('pay-idempotency-key').value = 'web-' + crypto.randomUUID().slice(0, 12);
  });

  $('inquiry-form').addEventListener('submit', async (e) => {
    e.preventDefault();
    try {
      const inputs = {};
      let firstVal = '';
      document.querySelectorAll('#pay-dynamic-inputs input').forEach((inp) => {
        const key = inp.dataset.inputKey;
        const val = key === 'mobileNumber'
          ? validateEgyptPhone(inp.value, 'Mobile number')
          : inp.value.trim();
        inputs[key] = val;
        if (!firstVal) firstVal = val;
      });
      const isAgent = state.user.role === 'AGENT';
      if (isAgent && !state.resolvedPayCustomerId) {
        throw new Error('Find and select the customer by mobile number first');
      }
      const payload = {
        biller_code: $('pay-biller').value,
        service_code: $('pay-service').value,
        customer_reference: firstVal,
        inputs,
        requested_amount: $('pay-requested-amount-wrap').classList.contains('hidden')
          ? null : Number($('pay-requested-amount').value),
        customer_id: isAgent ? state.resolvedPayCustomerId : null,
        customer_consent: isAgent ? $('pay-customer-consent').checked : null,
      };
      const { data } = await api('/api/payments/inquiries', { method: 'POST', body: JSON.stringify(payload) });
      state.currentInquiry = data;
      $('inquiry-quote-empty').classList.add('hidden');
      $('inquiry-quote-box').classList.remove('hidden');
      $('payment-result-box').classList.add('hidden');
      $('q-biller').textContent = `${data.biller_code} · ${data.service_code}`;
      $('q-bill').textContent = `${Number(data.bill_amount).toFixed(2)} ${data.currency}`;
      $('q-fee').textContent = Number(data.fee_amount) === 0
        ? `0.00 ${data.currency} (FREE PROMO)`
        : `${Number(data.fee_amount).toFixed(2)} ${data.currency}`;
      $('q-total').textContent = `${Number(data.total_amount).toFixed(2)} ${data.currency}`;
      $('pay-idempotency-key').value = 'web-' + crypto.randomUUID().slice(0, 12);
      toast('Live bill quote ready!');
    } catch (err) { toast(err.message, true); }
  });

  async function submitPayment() {
    if (!state.currentInquiry) return;
    try {
      const isAgent = state.user.role === 'AGENT';
      const key = $('pay-idempotency-key').value.trim();
      const body = {
        inquiry_id: state.currentInquiry.inquiry_id,
        expected_total: state.currentInquiry.total_amount,
        customer_id: isAgent ? state.resolvedPayCustomerId : null,
        customer_consent: isAgent ? $('pay-customer-consent').checked : null,
      };
      const { data, headers } = await api('/api/payments', {
        method: 'POST',
        headers: { 'Idempotency-Key': key },
        body: JSON.stringify(body),
      });
      const box = $('payment-result-box');
      box.classList.remove('hidden');
      const replayHeader = headers.get('Idempotent-Replay') || String(data.idempotent_replay);
      let bannerHtml = '';
      if (data.status === 'COMPLETED') {
        bannerHtml = `<div class="result-banner ok">Funds captured and payment confirmed by biller. Receipt queued to RabbitMQ Notifications.</div>`;
      } else if (data.status === 'REFUNDED' || data.status === 'FAILED') {
        bannerHtml = `<div class="result-banner warn">Biller refused the payment (${data.reason_code || 'BILLER_REFUSED'}). Held funds were automatically released back to Available Balance.</div>`;
      } else if (data.status === 'UNKNOWN') {
        bannerHtml = `<div class="result-banner warn">Biller did not respond in time. Funds remain safely HELD while automated T+1m/5m/15m re-queries run.</div>`;
      }
      box.innerHTML = `
        <div><strong>Reference:</strong> <code>${data.payment_reference}</code></div>
        <div style="margin-top:0.35rem;"><strong>Status:</strong> ${statusBadge(data.status)}
          ${replayHeader === 'true' ? '<span class="badge badge-info">IDEMPOTENT REPLAY (NO DOUBLE CHARGE)</span>' : ''}</div>
        <div style="margin-top:0.35rem;"><strong>Total:</strong> ${Number(data.total_amount).toFixed(2)} EGP</div>
        ${bannerHtml}`;
      toast(`Payment ${data.status}`);
      await refreshTopbarBalance();
    } catch (err) { toast(err.message, true); }
  }

  $('confirm-pay-btn').addEventListener('click', submitPayment);
  $('replay-pay-btn').addEventListener('click', submitPayment);

  $('support-search-form').addEventListener('submit', async (e) => {
    e.preventDefault();
    try {
      const ref = $('support-search-ref').value.trim();
      const { data } = await api(`/api/support/payments/${encodeURIComponent(ref)}`);
      const el = $('support-timeline-result');
      el.classList.remove('hidden');
      el.innerHTML = `
        <div style="display:flex;justify-content:space-between;flex-wrap:wrap;gap:0.5rem;">
          <div><strong>${data.payment.payment_reference}</strong> · ${data.payment.biller_code}</div>
          <div>${statusBadge(data.payment.status)} · <strong>${Number(data.payment.total_amount).toFixed(2)} EGP</strong></div>
        </div>
        <ul class="timeline-list">
          ${data.timeline.map((t) => `
            <li class="timeline-item">
              <div><strong>${t.event_type}</strong> <span class="muted">(${formatTime(t.occurred_at)})</span></div>
              <div class="helper-text">${JSON.stringify(t.details)}</div>
            </li>`).join('')}
        </ul>`;
    } catch (err) { toast(err.message, true); }
  });

  $('recon-fill-sample-btn').addEventListener('click', async () => {
    const biller = $('recon-biller').value;
    const port = biller === 'ELECTROCO' ? 8081 : biller === 'AQUACO' ? 8082 : 8083;
    try {
      const res = await fetch(`http://localhost:${port}/mock/settlement`);
      const csv = await res.text();
      if (csv && csv.trim().split('\n').length > 1) {
        $('recon-csv').value = csv.trim();
        toast(`Loaded ${biller} live mock settlement CSV`);
        return;
      }
    } catch {
      // fall through to sample template
    }
    const nowIso = new Date().toISOString();
    $('recon-csv').value = [
      'payment_reference,biller_reference,amount,timestamp,status',
      `PL-SAMPLE-001,INV-9001,350.00,${nowIso},PAID`,
    ].join('\n');
    toast('Loaded sample settlement CSV format');
  });

  $('recon-form').addEventListener('submit', async (e) => {
    e.preventDefault();
    try {
      const { data } = await api('/api/support/reconciliation/run', {
        method: 'POST',
        body: JSON.stringify({
          billerCode: $('recon-biller').value,
          fileDate: $('recon-date').value,
          csvContent: $('recon-csv').value,
        }),
      });
      toast(`Reconciled: ${data.matchedCount} matched, ${data.resolvedCount} resolved, ${data.flaggedCount} flagged`);
      await loadReconView();
    } catch (err) { toast(err.message, true); }
  });

  $('recon-dispatch-btn').addEventListener('click', async () => {
    try {
      const { data } = await api('/api/support/reconciliation/dispatch', {
        method: 'POST',
        body: JSON.stringify({
          billerCode: $('recon-biller').value,
          fileDate: $('recon-date').value,
          csvContent: $('recon-csv').value,
        }),
      });
      toast(data.message);
      setTimeout(loadReconView, 1200);
    } catch (err) { toast(err.message, true); }
  });

  $('load-daily-totals-btn').addEventListener('click', loadDailyTotals);

  $('promo-form').addEventListener('submit', async (e) => {
    e.preventDefault();
    try {
      const code = $('promo-code').value.trim();
      await api(`/api/admin/fees/promotions/${encodeURIComponent(code)}`, {
        method: 'PUT',
        body: JSON.stringify({
          billerCode: $('promo-biller').value,
          promotionName: $('promo-name').value.trim(),
          startDate: $('promo-start').value,
          endDate: $('promo-end').value,
          active: $('promo-active').checked,
          reason: $('promo-reason').value.trim(),
        }),
      });
      toast('Promotion saved!');
      await loadAdminView();
    } catch (err) { toast(err.message, true); }
  });

  $('staff-form').addEventListener('submit', async (e) => {
    e.preventDefault();
    try {
      const phone = validateEgyptPhone($('staff-phone').value, 'Staff mobile');
      await api('/api/v1/accounts/staff', {
        method: 'POST',
        body: JSON.stringify({
          fullName: $('staff-name').value.trim(),
          phone,
          email: $('staff-email').value.trim() || null,
          password: $('staff-password').value,
          role: $('staff-role').value,
        }),
      });
      toast('Staff/Agent account provisioned!');
      $('staff-form').reset();
      await loadAdminView();
    } catch (err) { toast(err.message, true); }
  });

  // Boot check
  if (state.token && state.user) {
    enterApp();
  }
})();
