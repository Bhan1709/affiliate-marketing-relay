(function () {
  'use strict';

  const CONSENT_KEY = 'acme_demo_consent';
  const PRODUCT = { sku: 'JACKET-ALPINE', name: 'Alpine Jacket', price: 180.0 };
  const app = document.getElementById('app');
  const consentBar = document.getElementById('consent');
  const clickIdEl = document.getElementById('click-id');

  let order = null;

  function consent() {
    try { return localStorage.getItem(CONSENT_KEY); } catch (ignored) { return null; }
  }

  function saveConsent(value) {
    try { localStorage.setItem(CONSENT_KEY, value); } catch (ignored) {}
  }

  function newOrderId() {
    return 'ORD-' + Date.now().toString(36).toUpperCase()
      + '-' + Math.random().toString(36).slice(2, 6).toUpperCase();
  }

  function navigate(path) {
    if (location.pathname !== path) history.pushState({}, '', path);
    render();
  }

  function reportSale() {
    if (!order) return;
    order.reports += 1;
    if (window.relay && window.relay.loaded) {
      order.reportedBy = 'tag';
      window.relay('trackConversion', {
        orderId: order.id,
        amount: order.amount,
        currency: 'USD',
        items: order.items
      });
    } else {
      order.reportedBy = 'server';
      void reportSaleFromServer(order);
    }
    render();
  }

  /**
   * Fallback: report the sale with plain HTTP the way a shop's backend would
   * when the browser tag never loaded. No click ID is attached, so Relay has
   * no way to credit a partner and must reject the sale — the tracking loss
   * this project is built to measure.
   */
  async function reportSaleFromServer(sale) {
    let message;
    try {
      const response = await fetch('http://localhost:8080/api/v1/conversions', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          program: 'acme',
          eventType: 'Online Sale',
          orderRef: sale.id,
          amount: sale.amount,
          currency: 'USD',
          items: sale.items,
          source: 'SERVER'
        })
      });
      if (sale.reports === 1) {
        message = 'The tag never loaded, so the shop reported this sale from its own server. No click ID is attached — Relay will reject it and the click shows up as tracking loss.';
      } else {
        message = 'Same sale sent again (' + sale.reports
          + ' reports). Relay keeps the first conversion and returns the original.';
      }
      if (response.status !== 202 && response.status !== 200) {
        message = 'Server report failed with HTTP ' + response.status + '.';
      }
    } catch (ignored) {
      message = 'Could not reach Relay on port 8080.';
    }
    if (order === sale) {
      order.serverReportMessage = message;
      render();
    }
  }

  async function refundSale() {
    if (!order || order.reversed || order.refunding) return;
    order.refunding = true;
    order.refundMessage = 'Sending the refund…';
    render();
    try {
      const response = await fetch('http://localhost:8080/api/v1/conversions/reverse', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          program: 'acme',
          eventType: 'Online Sale',
          orderRef: order.id
        })
      });
      order.refunding = false;
      if (response.status === 204) {
        order.reversed = true;
        order.refundMessage = 'Refund sent. Relay reversed the commission in the ledger.';
      } else {
        order.refundMessage = 'Refund failed with HTTP ' + response.status + '.';
      }
    } catch (ignored) {
      order.refunding = false;
      order.refundMessage = 'Could not reach Relay on port 8080.';
    }
    render();
  }

  function renderProduct() {
    app.innerHTML = `
      <section class="card product">
        <div class="product-art" aria-hidden="true"><span>ACME</span></div>
        <div class="product-info">
          <p class="eyebrow">Acme Outdoors</p>
          <h1>Alpine Jacket</h1>
          <p class="price">$180.00</p>
          <p>Three-layer shell built for long trails and unpredictable weather. A demo product with one job: let you test Relay tracking.</p>
          <button class="primary" type="button" data-action="add-to-cart">Add to cart</button>
        </div>
      </section>`;
  }

  function renderCart() {
    app.innerHTML = `
      <section class="card">
        <p class="eyebrow">Step 1 of 2</p>
        <h1>Your cart</h1>
        <div class="line-item">
          <span>Alpine Jacket <small>(${PRODUCT.sku})</small></span>
          <span class="price">$180.00</span>
        </div>
        <button class="primary" type="button" data-action="checkout">Proceed to checkout</button>
        <button class="link" type="button" data-action="keep-shopping">Keep shopping</button>
      </section>`;
  }

  function renderCheckout() {
    app.innerHTML = `
      <section class="card">
        <p class="eyebrow">Step 2 of 2</p>
        <h1>Checkout</h1>
        <div class="line-item">
          <span>Alpine Jacket</span>
          <span class="price">$180.00</span>
        </div>
        <p class="hint">Placing the order calls <code>relay('trackConversion', ...)</code>. No payment details are collected.</p>
        <button class="primary" type="button" data-action="place-order">Place order</button>
      </section>`;
  }

  function renderConfirmation() {
    app.innerHTML = `
      <section class="card">
        <p class="eyebrow">Order placed</p>
        <h1>Thanks for the order</h1>
        <p>Order <strong id="order-id"></strong> was reported to Relay.</p>
        <p id="replay-status" class="hint"></p>
        <button class="primary" type="button" data-action="resend-sale">Send the same sale again</button>
        <button class="link" type="button" data-action="refund-order" ${order.reversed ? 'disabled' : ''}>${order.reversed ? 'Refund sent' : 'Refund this order'}</button>
        <p id="refund-status" class="hint"></p>
        <button class="link" type="button" data-action="new-order">Start a new order</button>
      </section>`;
    document.getElementById('order-id').textContent = order.id;
    const status = document.getElementById('replay-status');
    if (order.reportedBy === 'server') {
      status.textContent = order.serverReportMessage
        || 'The shop is reporting this sale from its own server…';
    } else if (order.reports === 1) {
      status.textContent = 'The tag sent this sale with a keepalive fetch. Relay should reply 202 Accepted.';
    } else {
      status.textContent = 'Same sale sent again (' + order.reports
        + ' reports). Relay should reply 200 OK and keep the first conversion.';
    }
    if (order.refundMessage) {
      document.getElementById('refund-status').textContent = order.refundMessage;
    }
  }

  function renderClickId() {
    if (!window.relay) {
      clickIdEl.textContent = 'tag not loaded';
      return;
    }
    window.relay('generateClickId', function (clickId) {
      clickIdEl.textContent = clickId || 'none (visit through a tracking link first)';
    });
  }

  function render() {
    const path = location.pathname;
    if (path === '/cart') {
      renderCart();
    } else if (path === '/checkout') {
      if (order) renderConfirmation();
      else renderCheckout();
    } else {
      renderProduct();
    }
    renderClickId();
  }

  app.addEventListener('click', function (event) {
    const actionEl = event.target.closest('[data-action]');
    if (!actionEl) return;
    const action = actionEl.getAttribute('data-action');
    if (action === 'add-to-cart') {
      navigate('/cart');
    } else if (action === 'keep-shopping') {
      navigate('/jackets/alpine');
    } else if (action === 'checkout') {
      navigate('/checkout');
    } else if (action === 'place-order') {
      order = {
        id: newOrderId(),
        amount: PRODUCT.price,
        items: [{ sku: PRODUCT.sku, quantity: 1, price: PRODUCT.price }],
        reports: 0,
        reversed: false,
        refunding: false,
        refundMessage: ''
      };
      reportSale();
    } else if (action === 'resend-sale') {
      reportSale();
    } else if (action === 'refund-order') {
      void refundSale();
    } else if (action === 'new-order') {
      order = null;
      navigate('/jackets/alpine');
    }
  });

  document.addEventListener('click', function (event) {
    const link = event.target.closest('a[data-link]');
    if (!link) return;
    event.preventDefault();
    navigate('/');
  });

  document.getElementById('accept-analytics').addEventListener('click', function () {
    saveConsent('analytics');
    consentBar.hidden = true;
    if (window.relay) window.relay('setConsent', { analytics: true });
    renderClickId();
  });

  document.getElementById('decline-analytics').addEventListener('click', function () {
    saveConsent('declined');
    consentBar.hidden = true;
  });

  window.addEventListener('popstate', render);

  consentBar.hidden = Boolean(consent());
  render();
})();