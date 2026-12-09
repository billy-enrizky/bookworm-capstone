(() => {
  "use strict";

  const app = document.getElementById("app");
  const toastEl = document.getElementById("toast");
  const overlayRoot = document.getElementById("overlay-root");
  const state = {
    me: null,
    cartCount: 0,
    home: null,
    filters: { category: "", q: "", language: "", format: "", price: "", sort: "relevance" },
    resultSize: 9,
    quote: null,
    coupon: "",
    points: 0,
    address: {},
    paymentOrder: null,
    confirmCancelId: null,
    overlayReturnFocus: null,
    loginTab: "login",
  };

  const statusLabel = {
    PENDING_PAYMENT: "Awaiting payment",
    PAID: "Paid",
    SHIPPED: "Shipped",
    DELIVERED: "Delivered",
    CANCELLED: "Cancelled",
    EXPIRED: "Expired",
  };

  class ApiError extends Error {
    constructor(message, status, code, errors) {
      super(message);
      this.status = status;
      this.code = code;
      this.errors = errors || [];
    }
  }

  function esc(value) {
    return String(value == null ? "" : value)
      .replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;").replace(/'/g, "&#39;");
  }

  const cad = new Intl.NumberFormat("en-CA", { style: "currency", currency: "CAD" });
  const money = (cents) => cad.format((Number(cents) || 0) / 100);
  const dateFmt = new Intl.DateTimeFormat("en-CA", { year: "numeric", month: "short", day: "numeric" });
  const dateTimeFmt = new Intl.DateTimeFormat("en-CA", { dateStyle: "medium", timeStyle: "short" });

  function date(value) {
    if (!value) return "";
    if (/^\d{4}-\d{2}-\d{2}$/.test(value)) {
      const [y, m, d] = value.split("-").map(Number);
      return dateFmt.format(new Date(y, m - 1, d));
    }
    const parsed = new Date(value);
    return Number.isNaN(parsed.getTime()) ? "" : dateFmt.format(parsed);
  }

  function dateTime(value) {
    if (!value) return "";
    const d = new Date(value);
    return Number.isNaN(d.getTime()) ? "" : dateTimeFmt.format(d);
  }

  function stars(rating, labelPrefix) {
    const rounded = Math.round(Number(rating) || 0);
    const marks = Array.from({ length: 5 }, (_, i) =>
      `<span class="${i < rounded ? "" : "muted-star"}" aria-hidden="true">★</span>`).join("");
    const label = labelPrefix || `${(Number(rating) || 0).toFixed(1)} out of 5`;
    return `<span class="stars" role="img" aria-label="${esc(label)}">${marks}</span>`;
  }

  function initials(name) {
    return String(name || "?").split(/\s+/).slice(0, 2).map((p) => p[0]).join("").toUpperCase();
  }

  async function api(path, options = {}) {
    const opts = { credentials: "same-origin", ...options };
    opts.headers = { Accept: "application/json", ...(options.headers || {}) };
    if (options.body && typeof options.body !== "string") {
      opts.body = JSON.stringify(options.body);
      opts.headers["Content-Type"] = "application/json";
    }
    const res = await fetch(path, opts);
    if (res.status === 204) return null;
    const type = res.headers.get("content-type") || "";
    let data = null;
    if (type.includes("json")) {
      data = await res.json().catch(() => null);
    }
    if (!res.ok) {
      throw new ApiError(data && data.detail ? data.detail : `Request failed (${res.status})`,
        res.status, data && data.code, data && data.errors);
    }
    return data;
  }

  function updateHeader() {
    const me = state.me;
    const count = me ? me.cartCount : state.cartCount;
    const countEl = document.getElementById("cart-count");
    if (countEl) {
      countEl.textContent = String(count || 0);
      countEl.setAttribute("aria-label", `${count || 0} items in cart`);
    }
    const account = document.getElementById("account-link");
    if (account) {
      if (me && !me.customer.guest) {
        account.textContent = `Hi, ${me.customer.displayName.split(" ")[0]}`;
        account.href = "#/account";
      } else {
        account.textContent = "Sign in";
        account.href = "#/login";
      }
    }
    document.querySelectorAll(".primary-nav a[data-nav]").forEach((a) => a.removeAttribute("aria-current"));
  }

  function setActiveNav(key) {
    document.querySelectorAll(".primary-nav a[data-nav]").forEach((a) => {
      if (a.dataset.nav === key) a.setAttribute("aria-current", "page");
    });
  }

  let toastTimer = null;
  function toast(message, isError) {
    toastEl.textContent = message;
    toastEl.classList.toggle("error", Boolean(isError));
    toastEl.hidden = false;
    window.clearTimeout(toastTimer);
    toastTimer = window.setTimeout(() => { toastEl.hidden = true; }, 3600);
  }

  function loading(label) {
    return `<div class="loading"><div class="spinner" aria-hidden="true"></div><p>${esc(label || "Loading")}</p></div>`;
  }

  function errorPanel(err) {
    return `<div class="empty-state" role="alert"><h1>Something went wrong</h1>
      <p>${esc(err && err.message ? err.message : "The page could not load.")}</p>
      <a class="btn btn-primary" href="#/">Back to the shelf</a></div>`;
  }

  async function loadSession(createIfMissing) {
    try {
      state.me = await api("/api/session");
    } catch (err) {
      if (err.status === 401 && createIfMissing) {
        state.me = await api("/api/session", { method: "POST" });
      } else {
        state.me = null;
      }
    }
    if (state.me) state.cartCount = state.me.cartCount;
    updateHeader();
    return state.me;
  }

  function requireLogin(next) {
    state.loginNext = next || location.hash;
    location.hash = `#/login?next=${encodeURIComponent(state.loginNext)}`;
  }

  function currentRoute() {
    const raw = location.hash.replace(/^#/, "") || "/";
    const [path, query] = raw.split("?");
    return { path, params: new URLSearchParams(query || "") };
  }

  function coverUrl(book) {
    return `/api/catalog/books/${book.id}/cover.svg`;
  }

  function coverImg(book, cls) {
    return `<img class="${cls || "cover"}" src="${coverUrl(book)}" alt="Cover of ${esc(book.title)} by ${esc(book.author)}" width="400" height="600" loading="lazy">`;
  }

  function tagList(book) {
    if (!book.tags || !book.tags.length) return "";
    return `<ul class="tag-list" aria-label="Genres">${book.tags.map((t) => `<li>${esc(t)}</li>`).join("")}</ul>`;
  }

  function priceRow(book) {
    const list = book.listPriceCents > book.priceCents
      ? `<span class="list-price">${money(book.listPriceCents)}</span>` : "";
    return `<div class="price-row"><span class="price">${money(book.priceCents)}</span>${list}</div>`;
  }

  function addButton(book, small) {
    const disabled = book.availableStock < 1;
    return `<button class="btn ${small ? "btn-sm " : ""}btn-primary" data-action="add" data-book-id="${book.id}"
      aria-label="${disabled ? `${esc(book.title)} is out of stock` : `Add ${esc(book.title)} to cart`}" ${disabled ? "disabled" : ""}>
      ${disabled ? "Out of stock" : "Add to cart"}</button>`;
  }

  function bookCard(book) {
    return `<article class="book-card">
      <a class="cover-link" href="#/book/${encodeURIComponent(book.slug)}" aria-hidden="true" tabindex="-1">${coverImg(book)}</a>
      <div class="book-body">
        <h3><a href="#/book/${encodeURIComponent(book.slug)}">${esc(book.title)}</a></h3>
        <p class="byline">by <span>${esc(book.author)}</span></p>
        <p class="book-desc">${esc(book.description)}</p>
        <p class="book-meta">${esc(book.format)} · ${esc(book.language)}</p>
        ${tagList(book)}
        ${priceRow(book)}
        <p class="delivery">Delivery by <strong>${esc(book.deliveryBy)}</strong></p>
        <div class="card-actions">${addButton(book, true)}</div>
      </div>
    </article>`;
  }

  function bookGrid(books) {
    return `<div class="book-grid">${books.map(bookCard).join("")}</div>`;
  }

  function starInput(name) {
    return `<div class="star-input" role="radiogroup" aria-label="Rating">` +
      [5, 4, 3, 2, 1].map((n) => `<input type="radio" id="${name}-${n}" name="${name}" value="${n}" ${n === 5 ? "" : ""}>
        <label for="${name}-${n}"><span aria-hidden="true">★</span><span class="visually-hidden">${n} out of 5 stars</span></label>`).join("") +
      `</div>`;
  }

  function trapFocus(event) {
    if (event.key !== "Tab") return;
    const dialog = document.querySelector(".overlay:not([hidden]) .dialog");
    if (!dialog) return;
    const focusables = Array.from(dialog.querySelectorAll(
      'a[href], button:not([disabled]), input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])'
    )).filter((el) => el.offsetParent !== null);
    if (!focusables.length) return;
    const first = focusables[0];
    const last = focusables[focusables.length - 1];
    if (event.shiftKey && document.activeElement === first) {
      event.preventDefault(); last.focus();
    } else if (!event.shiftKey && document.activeElement === last) {
      event.preventDefault(); first.focus();
    }
  }

  function closeOverlay() {
    const overlay = overlayRoot.querySelector(".overlay");
    if (overlay) overlay.remove();
    state.paymentOrder = null;
    if (state.overlayReturnFocus && state.overlayReturnFocus.isConnected) {
      state.overlayReturnFocus.focus();
    } else {
      const main = document.getElementById("main");
      if (main) main.focus();
    }
    state.overlayReturnFocus = null;
  }

  function openOverlay(html, focusSelector) {
    state.overlayReturnFocus = document.activeElement;
    overlayRoot.innerHTML = `<div class="overlay">${html}</div>`;
    const target = overlayRoot.querySelector(focusSelector || "button, input, a[href]");
    if (target) target.focus();
  }

  // ---------------------------------------------------------------- catalogue

  function filtersActive() {
    const f = state.filters;
    return Boolean(f.category || f.q || f.language || f.format || f.price || f.sort !== "relevance");
  }

  function filterBarHtml() {
    const languages = state.home ? state.home.languages : [];
    const formats = state.home ? state.home.formats : [];
    const f = state.filters;
    return `<form class="filter-bar" id="filter-form" role="search" aria-label="Filter the catalogue">
      <div class="field search-field">
        <label for="search">Search</label>
        <input id="search" name="q" type="search" value="${esc(f.q)}" placeholder="Search titles or authors" autocomplete="off">
        <svg class="search-icon" width="20" height="20" viewBox="0 0 24 24" aria-hidden="true"><circle cx="10.5" cy="10.5" r="6.5" fill="none" stroke="currentColor" stroke-width="2"/><path d="M15.5 15.5 21 21" stroke="currentColor" stroke-width="2" stroke-linecap="round"/></svg>
      </div>
      <div class="field">
        <label for="language">Language</label>
        <select id="language" name="language">
          <option value="">All</option>
          ${languages.map((l) => `<option value="${esc(l)}" ${f.language === l ? "selected" : ""}>${esc(l)}</option>`).join("")}
        </select>
      </div>
      <div class="field">
        <label for="format">Format</label>
        <select id="format" name="format">
          <option value="">All</option>
          ${formats.map((x) => `<option value="${esc(x)}" ${f.format === x ? "selected" : ""}>${esc(x)}</option>`).join("")}
        </select>
      </div>
      <div class="field">
        <label for="price">Price range</label>
        <select id="price" name="price">
          <option value="">All</option>
          <option value="0-1500" ${f.price === "0-1500" ? "selected" : ""}>Under $15.00</option>
          <option value="1500-2500" ${f.price === "1500-2500" ? "selected" : ""}>$15.00 to $25.00</option>
          <option value="2500-999999" ${f.price === "2500-999999" ? "selected" : ""}>Over $25.00</option>
        </select>
      </div>
      <div class="field">
        <label for="sort">Sort by</label>
        <select id="sort" name="sort">
          <option value="relevance" ${f.sort === "relevance" ? "selected" : ""}>Relevance</option>
          <option value="rating" ${f.sort === "rating" ? "selected" : ""}>Rating</option>
          <option value="price-asc" ${f.sort === "price-asc" ? "selected" : ""}>Price, low to high</option>
          <option value="price-desc" ${f.sort === "price-desc" ? "selected" : ""}>Price, high to low</option>
          <option value="newest" ${f.sort === "newest" ? "selected" : ""}>Newest</option>
        </select>
      </div>
    </form>`;
  }

  function categoryRailHtml() {
    const cats = state.home ? state.home.categories : [];
    return `<aside class="category-rail" aria-label="Categories">
      <h2>Categories</h2>
      <ul class="category-list">
        <li><button type="button" data-action="category" data-category="" aria-pressed="${state.filters.category === ""}">
          <span>All</span><span class="count">${cats.reduce((n, c) => n + Number(c.bookCount || 0), 0)}</span></button></li>
        ${cats.map((c) => `<li><button type="button" data-action="category" data-category="${esc(c.slug)}" aria-pressed="${state.filters.category === c.slug}">
          <span>${esc(c.name)}</span><span class="count">${c.bookCount}</span></button></li>`).join("")}
      </ul>
    </aside>`;
  }

  function sectionHtml(title, note, books) {
    if (!books || !books.length) return "";
    return `<section class="section" aria-labelledby="s-${title.replace(/\W+/g, "-").toLowerCase()}">
      <div class="section-head"><h2 id="s-${title.replace(/\W+/g, "-").toLowerCase()}">${esc(title)}</h2>
      ${note ? `<p class="section-note">${esc(note)}</p>` : ""}</div>
      ${bookGrid(books)}
    </section>`;
  }

  function homeSectionsHtml() {
    const home = state.home;
    return `<div id="home-sections">
      ${sectionHtml("Recommended for You", home.recommendationSource, home.recommended)}
      ${sectionHtml("Bestsellers this Month", "", home.bestsellers)}
      ${sectionHtml("New Launches", "", home.newLaunches)}
    </div>`;
  }

  async function renderCatalog() {
    setActiveNav("home");
    document.title = "Book Worm · Browse books";
    app.innerHTML = loading("Opening the shelf");
    try {
      state.home = await api("/api/catalog/home");
      state.filters = { category: "", q: "", language: "", format: "", price: "", sort: "relevance" };
      state.resultSize = 9;
      app.innerHTML = `<div class="page-head">
          <p class="eyebrow">The Book Worm shelf</p>
          <h1>Find your next read</h1>
          <p>Browse by category, filter by language, format and price, then read the reviews before you buy.</p>
        </div>
        <div class="catalog-layout">
          ${categoryRailHtml()}
          <div>
            ${filterBarHtml()}
            <div id="results-region">${homeSectionsHtml()}</div>
          </div>
        </div>`;
      bindCatalog();
      document.getElementById("main").focus();
    } catch (err) {
      app.innerHTML = errorPanel(err);
    }
  }

  function bindCatalog() {
    const form = document.getElementById("filter-form");
    const region = document.getElementById("results-region");
    if (!form || !region) return;
    let timer = null;
    const sync = () => {
      const fd = new FormData(form);
      state.filters.q = String(fd.get("q") || "").trim();
      state.filters.language = String(fd.get("language") || "");
      state.filters.format = String(fd.get("format") || "");
      state.filters.price = String(fd.get("price") || "");
      state.filters.sort = String(fd.get("sort") || "relevance");
    };
    const update = () => {
      sync();
      state.resultSize = 9;
      refreshResults();
    };
    form.addEventListener("submit", (e) => { e.preventDefault(); update(); });
    form.addEventListener("change", update);
    form.querySelector("#search").addEventListener("input", () => {
      window.clearTimeout(timer);
      timer = window.setTimeout(update, 260);
    });
  }

  async function refreshResults() {
    const region = document.getElementById("results-region");
    if (!region) return;
    Array.from(document.querySelectorAll(".category-list button")).forEach((b) => {
      b.setAttribute("aria-pressed", String(b.dataset.category === state.filters.category));
    });
    if (!filtersActive()) { region.innerHTML = homeSectionsHtml(); return; }
    region.innerHTML = loading("Finding books");
    try {
      const params = new URLSearchParams();
      if (state.filters.category) params.set("category", state.filters.category);
      if (state.filters.q) params.set("q", state.filters.q);
      if (state.filters.language) params.set("language", state.filters.language);
      if (state.filters.format) params.set("format", state.filters.format);
      if (state.filters.price) {
        const [min, max] = state.filters.price.split("-");
        params.set("minPriceCents", min);
        params.set("maxPriceCents", max);
      }
      params.set("sort", state.filters.sort);
      params.set("size", String(state.resultSize));
      const data = await api(`/api/catalog/books?${params.toString()}`);
      const label = data.items.length === 1 ? "1 book" : `${data.items.length}${data.hasMore ? "+" : ""} books`;
      region.innerHTML = `<div class="results-head"><h2>Results</h2><p>${label}</p></div>
        ${data.items.length ? bookGrid(data.items) : `<div class="empty-state"><h2>No books match those filters</h2><p>Try a wider price range, another format, or clear the search.</p><button class="btn btn-secondary" data-action="clear-filters">Clear filters</button></div>`}
        ${data.hasMore ? `<div style="margin-top:24px"><button class="btn btn-secondary" data-action="more">Show more books</button></div>` : ""}`;
    } catch (err) {
      region.innerHTML = errorPanel(err);
    }
  }

  // ---------------------------------------------------------------- detail

  async function renderDetail(slug) {
    setActiveNav("home");
    app.innerHTML = loading("Opening the book");
    try {
      const [detail, related] = await Promise.all([
        api(`/api/catalog/books/${encodeURIComponent(slug)}`),
        api(`/api/catalog/books/${encodeURIComponent(slug)}/related`).catch(() => []),
      ]);
      const b = detail.book;
      document.title = `${b.title} · Book Worm`;
      let inWishlist = false;
      if (state.me && !state.me.customer.guest) {
        try {
          const list = await api("/api/wishlist");
          inWishlist = list.some((x) => x.id === b.id);
        } catch (e) { inWishlist = false; }
      }
      const catName = b.category;
      app.innerHTML = `<nav class="breadcrumbs" aria-label="Breadcrumb"><ul>
          <li><a href="#/">Home</a></li><li><a href="#/?category=${encodeURIComponent(b.categorySlug)}">${esc(catName)}</a></li>
          <li aria-current="page">${esc(b.title)}</li></ul></nav>
        <div class="detail-grid">
          <div>
            <div class="detail-top">
              <div class="detail-covers">
                ${coverImg(b, "detail-cover")}
              </div>
              <div class="detail-info">
                <h1>${esc(b.title)}</h1>
                <p class="byline">by <strong>${esc(b.author)}</strong></p>
                <div class="detail-blurb"><strong>From the back cover</strong>${esc(detail.blurb)}</div>
                <p class="description" style="margin-top:16px">${esc(b.description)}</p>
                ${tagList(b)}
                <div class="detail-stats">
                  <div class="stat"><span class="stat-label">Price</span><span class="stat-value">${money(b.priceCents)}</span></div>
                  <div class="stat"><span class="stat-label">Delivery</span><span class="stat-value">by ${esc(b.deliveryBy)}</span></div>
                  <div class="stat"><span class="stat-label">Availability</span><span class="stat-value">${b.availableStock > 0 ? (b.availableStock < 5 ? `Only ${b.availableStock} left` : "In stock") : "Out of stock"}</span></div>
                </div>
                <div class="detail-actions">
                  ${addButton(b)}
                  <button class="btn btn-secondary" data-action="wishlist" data-book-id="${b.id}" data-in="${inWishlist}">
                    ${inWishlist ? "In wishlist" : "Add to wishlist"}</button>
                </div>
                <dl class="meta-list">
                  <div><dt>Language</dt><dd>${esc(b.language)}</dd></div>
                  <div><dt>Format</dt><dd>${esc(b.format)}</dd></div>
                  <div><dt>Rating</dt><dd id="book-rating">${stars(b.rating, `${b.rating.toFixed(1)} out of 5 from ${b.ratingCount} reviews`)} <span class="note" id="book-rating-count">${b.ratingCount} reviews</span></dd></div>
                  <div><dt>Copies sold</dt><dd>${b.salesCount}</dd></div>
                  <div><dt>Publisher</dt><dd>${esc(detail.publisher)}</dd></div>
                  <div><dt>Published</dt><dd>${date(detail.publishedOn)}</dd></div>
                  <div><dt>ISBN</dt><dd>${esc(detail.isbn)}</dd></div>
                  <div><dt>Category</dt><dd>${esc(catName)}</dd></div>
                </dl>
              </div>
            </div>

            <section class="about-writer" aria-labelledby="writer-title">
              <h2 id="writer-title">About the writer</h2>
              <div class="writer-card">
                <div class="writer-avatar" style="background:${esc(detail.authorPhotoTone)}" aria-hidden="true">${esc(initials(b.author))}</div>
                <div><h3>${esc(b.author)}</h3><p>${esc(detail.authorBio)}</p></div>
              </div>
            </section>

            <section class="reviews" id="reviews" aria-labelledby="reviews-title">
              <h2 id="reviews-title">Reviews</h2>
              <div id="review-list">${reviewListHtml(detail.reviews)}</div>
              ${reviewFormHtml(b)}
            </section>
          </div>
          <aside class="related" aria-labelledby="related-title">
            <h2 id="related-title">Related Reads</h2>
            ${related.length ? related.map((r) => `<article class="related-card">
              <a href="#/book/${encodeURIComponent(r.slug)}" tabindex="-1" aria-hidden="true">${coverImg(r, "")}</a>
              <div><h3><a href="#/book/${encodeURIComponent(r.slug)}">${esc(r.title)}</a></h3>
                <p>by ${esc(r.author)}</p><p>${esc(r.format)} · ${money(r.priceCents)}</p></div>
            </article>`).join("") : `<p class="note">No related books yet.</p>`}
          </aside>
        </div>`;
      document.getElementById("main").focus();
    } catch (err) {
      app.innerHTML = errorPanel(err);
    }
  }

  function reviewListHtml(reviews) {
    if (!reviews || !reviews.length) {
      return `<p class="note">No reviews yet. Be the first reader to write one.</p>`;
    }
    return `<div class="review-list">${reviews.map((r) => `<article class="review">
      <div class="review-head"><strong>${esc(r.author)}</strong>${stars(r.rating, `${r.rating} out of 5`)}</div>
      <p>${esc(r.body)}</p>
      <p class="note">${date(r.createdAt)}</p></article>`).join("")}</div>`;
  }

  function reviewFormHtml(book) {
    if (!state.me || state.me.customer.guest) {
      return `<div class="review-form"><h3>Write a review</h3><p class="note">Create an account to review this book.</p>
        <a class="btn btn-secondary" href="#/login?next=${encodeURIComponent(`/book/${book.slug}`)}">Sign in to review</a></div>`;
    }
    return `<form class="review-form" id="review-form" data-slug="${esc(book.slug)}" novalidate>
      <h3>Write a review</h3>
      <div id="review-error"></div>
      ${starInput("rating")}
      <div class="field"><label for="review-body">Your review</label>
        <textarea id="review-body" name="body" minlength="10" maxlength="1000" required
          placeholder="What stood out? At least 10 characters."></textarea></div>
      <button class="btn btn-primary" type="submit">Submit review</button>
    </form>`;
  }

  // ---------------------------------------------------------------- cart

  function addressDefaults() {
    const name = state.me && !state.me.customer.guest ? state.me.customer.displayName.split(/\s+/) : ["", ""];
    return {
      firstName: state.address.firstName || name[0] || "",
      lastName: state.address.lastName || (name.length > 1 ? name.slice(1).join(" ") : ""),
      address1: state.address.address1 || "",
      address2: state.address.address2 || "",
      city: state.address.city || "",
      region: state.address.region || "",
      postalCode: state.address.postalCode || "",
      country: state.address.country || "Canada",
      phone: state.address.phone || "",
    };
  }

  function addressPanelHtml() {
    const a = addressDefaults();
    return `<section class="panel" aria-labelledby="address-title">
      <h2 id="address-title">Delivery address</h2>
      <div id="checkout-error"></div>
      <div class="form-grid">
        <div class="field"><label for="ship-first">First name</label><input id="ship-first" name="firstName" value="${esc(a.firstName)}" autocomplete="given-name" required></div>
        <div class="field"><label for="ship-last">Last name</label><input id="ship-last" name="lastName" value="${esc(a.lastName)}" autocomplete="family-name" required></div>
        <div class="field span-2"><label for="ship-address1">Address</label><input id="ship-address1" name="address1" value="${esc(a.address1)}" autocomplete="address-line1" required></div>
        <div class="field span-2"><label for="ship-address2">Address line 2 <span class="note">(optional)</span></label><input id="ship-address2" name="address2" value="${esc(a.address2)}" autocomplete="address-line2"></div>
        <div class="field"><label for="ship-city">City</label><input id="ship-city" name="city" value="${esc(a.city)}" autocomplete="address-level2" required></div>
        <div class="field"><label for="ship-region">Province or state</label><input id="ship-region" name="region" value="${esc(a.region)}" autocomplete="address-level1" required></div>
        <div class="field"><label for="ship-postal">Postal code</label><input id="ship-postal" name="postalCode" value="${esc(a.postalCode)}" autocomplete="postal-code" required></div>
        <div class="field"><label for="ship-country">Country</label><input id="ship-country" name="country" value="${esc(a.country)}" autocomplete="country-name" required></div>
        <div class="field span-2"><label for="ship-phone">Phone</label><input id="ship-phone" name="phone" value="${esc(a.phone)}" autocomplete="tel" inputmode="tel" required></div>
      </div>
      <p class="note">We use this address for delivery only. The order total is calculated on the server.</p>
    </section>`;
  }

  function cartLineHtml(line) {
    const b = line.book;
    return `<div class="cart-line">
      <a href="#/book/${encodeURIComponent(b.slug)}" tabindex="-1" aria-hidden="true">${coverImg(b, "")}</a>
      <div>
        <h3><a href="#/book/${encodeURIComponent(b.slug)}">${esc(b.title)}</a></h3>
        <p class="meta">by ${esc(b.author)} · ${esc(b.format)}</p>
        <div class="qty" role="group" aria-label="Quantity for ${esc(b.title)}">
          <button type="button" data-action="qty" data-book-id="${b.id}" data-delta="-1" aria-label="Decrease quantity of ${esc(b.title)}">−</button>
          <span aria-live="polite">${line.quantity}</span>
          <button type="button" data-action="qty" data-book-id="${b.id}" data-delta="1" aria-label="Increase quantity of ${esc(b.title)}">+</button>
        </div>
        <button class="link-button" type="button" data-action="remove-line" data-book-id="${b.id}" aria-label="Remove ${esc(b.title)} from cart">Remove</button>
      </div>
      <div class="line-total">${money(line.lineTotalCents)}</div>
    </div>`;
  }

  function summaryHtml() {
    const q = state.quote;
    if (!q) return `<p class="note">Add a book to see the total.</p>`;
    const notes = q.notes && q.notes.length ? q.notes.map((n) => `<p class="note">${esc(n)}</p>`).join("") : "";
    const points = state.me ? state.me.customer.availablePoints : 0;
    return `<h2>Order summary</h2>
      <dl>
        <div class="row"><dt>Subtotal</dt><dd>${money(q.subtotalCents)}</dd></div>
        ${q.couponDiscountCents ? `<div class="row discount"><dt>Coupon ${esc(q.couponCode || "")}</dt><dd>−${money(q.couponDiscountCents)}</dd></div>` : ""}
        ${q.pointsDiscountCents ? `<div class="row discount"><dt>Gift points (${q.giftPointsUsed})</dt><dd>−${money(q.pointsDiscountCents)}</dd></div>` : ""}
        <div class="row"><dt>Delivery</dt><dd>${q.deliveryCents === 0 ? "Free" : money(q.deliveryCents)}</dd></div>
        <div class="row"><dt>HST (${q.taxRatePercent}%)</dt><dd>${money(q.taxCents)}</dd></div>
        <div class="row total"><dt>Total</dt><dd>${money(q.totalCents)}</dd></div>
      </dl>
      <div class="coupon-row">
        <div class="field" style="flex:1"><label for="coupon">Coupon code</label>
          <input id="coupon" value="${esc(state.coupon)}" placeholder="READMORE10" autocomplete="off"></div>
        <button class="btn btn-secondary" type="button" data-action="apply-offer" style="align-self:end">Apply</button>
      </div>
      <div class="points-box">
        <label for="points">Use gift points <span class="note">(${points} available, 100 points = $1.00)</span></label>
        <input id="points" type="number" min="0" step="100" max="${points}" value="${state.points}">
        <p class="note" style="margin:8px 0 0">Points apply up to 20% of the subtotal. The server applies the exact cap.</p>
      </div>
      <div id="offer-error" role="alert"></div>
      ${notes}
      <button class="btn btn-primary btn-block" type="button" data-action="pay-now" style="margin-top:16px">
        Pay now${q ? ` · ${money(q.totalCents)}` : ""}</button>
      <p class="note" style="margin-top:10px">Delivery is free on subtotals of ${money(q.freeDeliveryThresholdCents)} or more. HST applies to the discounted subtotal.</p>`;
  }

  async function renderCart() {
    setActiveNav("home");
    document.title = "Shopping cart · Book Worm";
    app.innerHTML = loading("Loading the cart");
    try {
      const cart = await api("/api/cart");
      state.cart = cart;
      if (!cart.lines.length) {
        state.quote = null;
        app.innerHTML = `<div class="page-head"><h1>Shopping Cart</h1></div>
          <div class="empty-state"><h2>Your cart is empty</h2><p>Browse the shelf and add a book. Your cart is saved to this session.</p>
          <a class="btn btn-primary" href="#/">Browse books</a></div>`;
        return;
      }
      state.quote = cart.quote;
      if (state.coupon || state.points) {
        try {
          state.quote = await api("/api/cart/quote", { method: "POST", body: { couponCode: state.coupon || null, giftPoints: state.points || 0 } });
        } catch (e) { state.coupon = ""; state.points = 0; state.quote = cart.quote; }
      }
      const q = state.quote;
      app.innerHTML = `<div class="page-head"><h1>Shopping Cart</h1>
          <p>${cart.itemCount} ${cart.itemCount === 1 ? "item" : "items"} · prices in Canadian dollars</p></div>
        <div class="checkout-grid">
          <div>
            <section class="panel" aria-labelledby="items-title">
              <h2 id="items-title">Your books</h2>
              ${cart.lines.map(cartLineHtml).join("")}
            </section>
            ${addressPanelHtml()}
          </div>
          <aside class="panel summary" id="summary" aria-live="polite">${summaryHtml()}</aside>
        </div>`;
      document.getElementById("main").focus();
    } catch (err) {
      app.innerHTML = errorPanel(err);
    }
  }

  function readAddress() {
    const get = (id) => {
      const el = document.getElementById(id);
      return el ? el.value.trim() : "";
    };
    state.address = {
      firstName: get("ship-first"), lastName: get("ship-last"), address1: get("ship-address1"),
      address2: get("ship-address2"), city: get("ship-city"), region: get("ship-region"),
      postalCode: get("ship-postal"), country: get("ship-country"), phone: get("ship-phone"),
    };
    return state.address;
  }

  function validateAddress(a) {
    const errors = [];
    const required = [["firstName", "First name"], ["lastName", "Last name"], ["address1", "Address"],
      ["city", "City"], ["region", "Province or state"], ["postalCode", "Postal code"],
      ["country", "Country"], ["phone", "Phone"]];
    required.forEach(([key, label]) => { if (!a[key]) errors.push(`${label} is required.`); });
    if (a.postalCode && a.postalCode.length < 3) errors.push("Postal code looks too short.");
    if (a.phone && a.phone.replace(/\D/g, "").length < 7) errors.push("Phone number looks too short.");
    return errors;
  }

  function cartActionError(err, targetId) {
    const box = document.getElementById(targetId || "offer-error");
    if (!box) { toast(err.message, true); return; }
    let html = `<div class="form-error" role="alert">${esc(err.message)}`;
    if (err.errors && err.errors.length) {
      html += `<ul>${err.errors.map((e) => `<li>${esc(e.field)}: ${esc(e.message)}</li>`).join("")}</ul>`;
    }
    box.innerHTML = html + "</div>";
  }

  async function applyOffer() {
    const coupon = document.getElementById("coupon");
    const points = document.getElementById("points");
    state.coupon = coupon ? coupon.value.trim().toUpperCase() : "";
    state.points = points ? Math.max(0, parseInt(points.value || "0", 10) || 0) : 0;
    try {
      state.quote = await api("/api/cart/quote", { method: "POST", body: { couponCode: state.coupon || null, giftPoints: state.points } });
      const summary = document.getElementById("summary");
      summary.innerHTML = summaryHtml();
      const err = document.getElementById("offer-error");
      if (err) err.innerHTML = "";
      toast("Offer applied.");
    } catch (err) {
      state.coupon = "";
      state.points = 0;
      cartActionError(err, "offer-error");
    }
  }

  async function changeQuantity(bookId, delta) {
    readAddress();
    const line = state.cart.lines.find((l) => l.book.id === Number(bookId));
    if (!line) return;
    const qty = line.quantity + Number(delta);
    if (qty < 1) { await removeLine(bookId); return; }
    try {
      await api(`/api/cart/items/${bookId}`, { method: "PATCH", body: { quantity: qty } });
      await renderCart();
    } catch (err) {
      cartActionError(err, "offer-error");
    }
  }

  async function removeLine(bookId) {
    readAddress();
    try {
      await api(`/api/cart/items/${bookId}`, { method: "DELETE" });
      await renderCart();
      await loadSession(false);
    } catch (err) {
      cartActionError(err, "offer-error");
    }
  }

  async function payNow() {
    const address = readAddress();
    const errors = validateAddress(address);
    if (errors.length) {
      const box = document.getElementById("checkout-error");
      box.innerHTML = `<div class="form-error" role="alert">Check the address.<ul>${errors.map((e) => `<li>${esc(e)}</li>`).join("")}</ul></div>`;
      const first = document.getElementById("ship-first");
      if (first) first.focus();
      return;
    }
    if (!state.me || state.me.customer.guest) {
      requireLogin("#/cart");
      return;
    }
    const button = document.querySelector('[data-action="pay-now"]');
    if (button) { button.disabled = true; button.textContent = "Creating order..."; }
    try {
      const order = await api("/api/orders", {
        method: "POST",
        body: {
          firstName: address.firstName, lastName: address.lastName, address1: address.address1,
          address2: address.address2 || null, city: address.city, region: address.region,
          postalCode: address.postalCode, country: address.country, phone: address.phone,
          couponCode: state.coupon || null, giftPoints: state.points || 0,
        },
      });
      openPayment(order);
    } catch (err) {
      cartActionError(err, "checkout-error");
      if (button) { button.disabled = false; button.textContent = "Pay now"; }
    }
  }

  // ---------------------------------------------------------------- payment

  function openPayment(order) {
    state.paymentOrder = order;
    const wallet = state.me ? money(state.me.customer.walletCents) : "$0.00";
    openOverlay(`<div class="dialog payment-dialog" role="dialog" aria-modal="true" aria-labelledby="pay-title">
      <div class="payment-head">
        <div><h2 id="pay-title">Complete payment</h2><p class="note" style="margin:4px 0 0">Order ${esc(order.number)} · held until ${dateTime(order.expiresAt)}</p></div>
        <div style="display:flex;gap:16px;align-items:center"><span class="payment-amount">Payable amount: ${money(order.totalCents)}</span>
        <button class="dialog-close" type="button" data-action="close-overlay" aria-label="Close payment">Close</button></div>
      </div>
      <div class="payment-body">
        <div class="pay-tabs" role="tablist" aria-label="Payment method" id="pay-tabs">
          <button type="button" role="tab" id="tab-credit" aria-controls="panel-credit" aria-selected="true" data-tab="credit" tabindex="0">Credit card</button>
          <button type="button" role="tab" id="tab-debit" aria-controls="panel-debit" aria-selected="false" data-tab="debit" tabindex="-1">Debit card</button>
          <button type="button" role="tab" id="tab-upi" aria-controls="panel-upi" aria-selected="false" data-tab="upi" tabindex="-1">UPI</button>
          <button type="button" role="tab" id="tab-wallet" aria-controls="panel-wallet" aria-selected="false" data-tab="wallet" tabindex="-1">Wallet</button>
        </div>
        <div class="pay-panel">
          <form id="payment-form" data-tab="credit" novalidate>
            <div id="panel-credit" role="tabpanel" aria-labelledby="tab-credit">
              <h3>Credit card</h3>
              ${cardFieldsHtml("cc")}
            </div>
            <div id="panel-debit" role="tabpanel" aria-labelledby="tab-debit" hidden>
              <h3>Debit card</h3>
              ${cardFieldsHtml("dc")}
            </div>
            <div id="panel-upi" role="tabpanel" aria-labelledby="tab-upi" hidden>
              <h3>UPI</h3>
              <div class="field"><label for="upi-id">UPI id</label><input id="upi-id" name="upiId" placeholder="name@bank" autocomplete="off"></div>
            </div>
            <div id="panel-wallet" role="tabpanel" aria-labelledby="tab-wallet" hidden>
              <h3>Book Worm wallet</h3>
              <p>Available balance: <strong>${wallet}</strong></p>
              <p class="note">The wallet is debited in the same transaction that confirms the order. A second tab cannot spend the same balance.</p>
            </div>
            <div id="pay-error" role="alert"></div>
            <div class="pay-actions">
              <button class="btn btn-primary" type="submit" id="pay-submit">Pay ${money(order.totalCents)}</button>
              <span class="pay-hint" id="pay-hint">The same idempotency key returns the first result, so a retry never charges twice.</span>
            </div>
            <details class="demo-box" style="margin-top:18px">
              <summary>Demo payment details</summary>
              <p style="margin:8px 0 0">Success card: <code>4242 4242 4242 4242</code>. Decline card: <code>4000 0000 0000 0002</code>. Any future expiry and any 3 digit CVV. UPI: <code>reader@upi</code>, decline with <code>fail@upi</code>.</p>
            </details>
          </form>
        </div>
      </div>
    </div>`, "#tab-credit");
  }

  function cardFieldsHtml(prefix) {
    return `<div class="form-grid">
      <div class="field span-2"><label for="${prefix}-number">Card number</label>
        <input id="${prefix}-number" name="cardNumber" inputmode="numeric" autocomplete="cc-number" placeholder="XXXX XXXX XXXX XXXX"></div>
      <div class="field span-2"><label for="${prefix}-name">Name on card</label>
        <input id="${prefix}-name" name="cardName" autocomplete="cc-name" placeholder="Name as printed"></div>
      <div class="field"><label for="${prefix}-expiry">Expiry</label>
        <input id="${prefix}-expiry" name="cardExpiry" autocomplete="cc-exp" placeholder="MM/YY" inputmode="numeric"></div>
      <div class="field"><label for="${prefix}-cvv">Security code</label>
        <input id="${prefix}-cvv" name="cardCvv" autocomplete="cc-csc" placeholder="XXX" inputmode="numeric"></div>
    </div>`;
  }

  function selectPaymentTab(name, focus) {
    const tabs = Array.from(document.querySelectorAll("#pay-tabs [role=tab]"));
    tabs.forEach((tab) => {
      const selected = tab.dataset.tab === name;
      tab.setAttribute("aria-selected", String(selected));
      tab.tabIndex = selected ? 0 : -1;
    });
    const panels = { credit: "panel-credit", debit: "panel-debit", upi: "panel-upi", wallet: "panel-wallet" };
    Object.entries(panels).forEach(([key, id]) => {
      const panel = document.getElementById(id);
      if (panel) panel.hidden = key !== name;
    });
    const form = document.getElementById("payment-form");
    if (form) form.dataset.tab = name;
    if (focus) {
      const tab = document.getElementById(`tab-${name}`);
      if (tab) tab.focus();
    }
  }

  function paymentBody(form) {
    const tab = form.dataset.tab;
    if (tab === "credit" || tab === "debit") {
      const p = tab === "credit" ? "cc" : "dc";
      return {
        method: "CARD",
        cardNumber: form.querySelector(`#${p}-number`).value,
        cardName: form.querySelector(`#${p}-name`).value,
        cardExpiry: form.querySelector(`#${p}-expiry`).value,
        cardCvv: form.querySelector(`#${p}-cvv`).value,
      };
    }
    if (tab === "upi") return { method: "UPI", upiId: form.querySelector("#upi-id").value };
    return { method: "WALLET" };
  }

  async function submitPayment(form) {
    const order = state.paymentOrder;
    if (!order) return;
    const button = document.getElementById("pay-submit");
    const errorBox = document.getElementById("pay-error");
    errorBox.innerHTML = "";
    button.disabled = true;
    button.textContent = "Processing...";
    const key = (window.crypto && crypto.randomUUID) ? crypto.randomUUID() : `key-${Date.now()}-${Math.random().toString(36).slice(2)}`;
    try {
      const result = await api(`/api/orders/${order.id}/payments`, {
        method: "POST",
        headers: { "Idempotency-Key": key },
        body: paymentBody(form),
      });
      if (result.paymentStatus === "SUCCEEDED") {
        const confirmed = { ...order, status: result.orderStatus, totalCents: result.amountCents };
        closeOverlay();
        await loadSession(false);
        showConfirmation(confirmed, result);
      } else {
        errorBox.innerHTML = `<div class="form-error" role="alert">${esc(result.message)}${result.orderStatus !== "PENDING_PAYMENT" ? ` <a href="#/orders">See your orders</a>` : ""}</div>`;
        button.disabled = false;
        button.textContent = `Pay ${money(order.totalCents)}`;
      }
    } catch (err) {
      errorBox.innerHTML = `<div class="form-error" role="alert">${esc(err.message)}${err.code === "ORDER_EXPIRED" ? ` <a href="#/orders">See your orders</a>` : ""}</div>`;
      button.disabled = false;
      button.textContent = `Pay ${money(order.totalCents)}`;
    }
  }

  function showConfirmation(order, payment) {
    openOverlay(`<div class="dialog confirm-dialog" role="dialog" aria-modal="true" aria-labelledby="confirm-title" aria-describedby="confirm-desc">
      <div class="confirm-check" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none"><path d="m5 12.5 4.2 4.2L19 7" stroke="currentColor" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round"/></svg></div>
      <h2 id="confirm-title">Your purchase is complete</h2>
      <p class="lede" id="confirm-desc">Order ${esc(order.number)} is paid. A receipt was sent to ${esc(order.email)}.</p>
      <div class="confirm-items">
        ${order.items.map((i) => `<article class="confirm-item">
          <img src="/api/catalog/books/${i.bookId}/cover.svg" alt="Cover of ${esc(i.title)}" width="400" height="600">
          <div><h3>${esc(i.title)}</h3><p>by ${esc(i.author)}</p><p>${esc(i.format)} · ${i.quantity} × ${money(i.unitPriceCents)}</p></div>
        </article>`).join("")}
      </div>
      <div class="confirm-meta">
        <span>Total paid: <strong>${money(payment.amountCents)}</strong></span>
        <span>Payment: ${esc(payment.cardLast4 ? `card ending ${payment.cardLast4}` : "wallet")}</span>
        <span>Delivery: 2 to 4 business days</span>
      </div>
      <div class="order-actions" style="justify-content:center">
        <button class="btn btn-primary" type="button" data-action="continue-shopping">Continue shopping</button>
        <a class="btn btn-secondary" href="#/orders" data-action="view-orders">View your orders</a>
      </div>
      <p class="note" style="margin-top:18px">Keep this order number for support: <strong>${esc(order.number)}</strong></p>
    </div>`, '[data-action="continue-shopping"]');
  }

  // ---------------------------------------------------------------- orders

  function statusClass(status) {
    if (status === "PENDING_PAYMENT") return "pending";
    return String(status || "").toLowerCase();
  }

  function orderCard(order) {
    return `<article class="order-card" aria-labelledby="ord-${order.id}">
      <div class="order-head">
        <div><h2 id="ord-${order.id}">Order ${esc(order.number)}</h2>
          <p class="order-meta">Placed ${dateTime(order.createdAt)} · ${esc(order.items.length)} ${order.items.length === 1 ? "line" : "lines"} · ${money(order.totalCents)}</p></div>
        <span class="badge ${statusClass(order.status)}">${esc(statusLabel[order.status] || order.status)}</span>
      </div>
      <div class="order-items">
        ${order.items.map((i) => `<div class="order-thumb">
          <img src="/api/catalog/books/${i.bookId}/cover.svg" alt="" width="400" height="600" loading="lazy">
          <div><div class="t">${esc(i.title)}</div><div class="q">${esc(i.author)} · ${i.quantity} × ${money(i.unitPriceCents)}</div></div>
        </div>`).join("")}
      </div>
      ${order.status === "PENDING_PAYMENT" ? `<p class="note">Payment is open until ${dateTime(order.expiresAt)}. Stock is reserved for you.</p>` : ""}
      <div class="order-actions">
        ${order.canPay ? `<button class="btn btn-primary btn-sm" type="button" data-action="pay-order" data-order-id="${order.id}">Pay now</button>` : ""}
        ${order.canCancel ? `<button class="btn btn-secondary btn-sm" type="button" data-action="cancel-order" data-order-id="${order.id}">
          ${state.confirmCancelId === order.id ? "Confirm cancel" : "Cancel order"}</button>` : ""}
        <button class="btn btn-secondary btn-sm" type="button" data-action="buy-again" data-order-id="${order.id}">Buy again</button>
        ${order.paymentReference ? `<span class="order-meta">Payment ${esc(order.paymentReference)}</span>` : ""}
      </div>
    </article>`;
  }

  async function renderOrders() {
    setActiveNav("orders");
    document.title = "My orders · Book Worm";
    if (!state.me || state.me.customer.guest) {
      requireLogin("#/orders");
      return;
    }
    app.innerHTML = loading("Loading your orders");
    try {
      const orders = await api("/api/orders");
      app.innerHTML = `<div class="page-head"><p class="eyebrow">Order history</p><h1>My Orders</h1>
        <p>Every paid and pending order, with a Buy again button for the books you want to reread.</p></div>
        ${orders.length ? orders.map(orderCard).join("") : `<div class="empty-state"><h2>No orders yet</h2><p>Your first order will appear here with its status and total.</p><a class="btn btn-primary" href="#/">Browse books</a></div>`}`;
      document.getElementById("main").focus();
    } catch (err) {
      app.innerHTML = errorPanel(err);
    }
  }

  async function payOrder(orderId) {
    try {
      const order = await api(`/api/orders/${orderId}`);
      openPayment(order);
    } catch (err) { toast(err.message, true); }
  }

  async function cancelOrder(orderId) {
    if (state.confirmCancelId !== orderId) {
      state.confirmCancelId = orderId;
      await renderOrders();
      toast("Press Confirm cancel to release the reservation.");
      return;
    }
    try {
      await api(`/api/orders/${orderId}/cancel`, { method: "POST" });
      state.confirmCancelId = null;
      await renderOrders();
      toast("Order cancelled and stock released.");
    } catch (err) { toast(err.message, true); }
  }

  async function buyAgain(orderId) {
    try {
      const result = await api(`/api/orders/${orderId}/buy-again`, { method: "POST" });
      await loadSession(false);
      const skipped = result.skipped && result.skipped.length
        ? ` ${result.skipped.length} title(s) could not be added: ${result.skipped.join(", ")}.` : "";
      toast(`${result.addedLines} line(s) added to the cart.${skipped}`);
      location.hash = "#/cart";
    } catch (err) { toast(err.message, true); }
  }

  // ---------------------------------------------------------------- wishlist

  async function renderWishlist() {
    setActiveNav("wishlist");
    document.title = "My wishlist · Book Worm";
    if (!state.me || state.me.customer.guest) {
      requireLogin("#/wishlist");
      return;
    }
    app.innerHTML = loading("Loading your wishlist");
    try {
      const books = await api("/api/wishlist");
      app.innerHTML = `<div class="page-head"><p class="eyebrow">Saved for later</p><h1>My Wishlist</h1>
        <p>Books you saved. The list follows your account when you sign in.</p></div>
        ${books.length ? `<div class="wishlist-grid">${books.map((b) => `<article class="wish-card">
          ${coverImg(b, "")}
          <h2><a href="#/book/${encodeURIComponent(b.slug)}">${esc(b.title)}</a></h2>
          <p class="byline">by ${esc(b.author)}</p>
          ${priceRow(b)}
          <div class="card-actions">${addButton(b, true)}
            <button class="btn btn-secondary btn-sm" type="button" data-action="remove-wish" data-book-id="${b.id}">Remove</button></div>
        </article>`).join("")}</div>` : `<div class="empty-state"><h2>Your wishlist is empty</h2><p>Open a book and choose Add to wishlist.</p><a class="btn btn-primary" href="#/">Browse books</a></div>`}`;
      document.getElementById("main").focus();
    } catch (err) {
      app.innerHTML = errorPanel(err);
    }
  }

  // ---------------------------------------------------------------- auth

  function renderLogin() {
    document.title = "Sign in · Book Worm";
    if (state.me && !state.me.customer.guest) {
      location.hash = "#/account";
      return;
    }
    const next = currentRoute().params.get("next") || "";
    const tab = state.loginTab || "login";
    app.innerHTML = `<div class="auth-wrap">
      <div class="page-head" style="text-align:center"><p class="eyebrow">Your account</p><h1>${tab === "login" ? "Welcome back" : "Create an account"}</h1>
        <p>${tab === "login" ? "Sign in to pay, keep your wishlist and see every order." : "An account keeps your cart, wishlist, gift points and order history."}</p></div>
      <section class="panel">
        <div class="auth-tabs" role="tablist" aria-label="Account action">
          <button class="btn btn-secondary" type="button" role="tab" aria-selected="${tab === "login"}" data-action="auth-tab" data-tab="login">Sign in</button>
          <button class="btn btn-secondary" type="button" role="tab" aria-selected="${tab === "register"}" data-action="auth-tab" data-tab="register">Create account</button>
        </div>
        <div id="auth-error" role="alert"></div>
        <form class="auth-form" id="login-form" ${tab === "login" ? "" : "hidden"} novalidate>
          <div class="field"><label for="login-email">Email</label><input id="login-email" name="email" type="email" autocomplete="email" required></div>
          <div class="field"><label for="login-password">Password</label><input id="login-password" name="password" type="password" autocomplete="current-password" required></div>
          <button class="btn btn-primary btn-block" type="submit">Sign in</button>
        </form>
        <form class="auth-form" id="register-form" ${tab === "register" ? "" : "hidden"} novalidate>
          <div class="field"><label for="reg-name">Display name</label><input id="reg-name" name="displayName" autocomplete="name" required></div>
          <div class="field"><label for="reg-email">Email</label><input id="reg-email" name="email" type="email" autocomplete="email" required></div>
          <div class="field"><label for="reg-password">Password</label><input id="reg-password" name="password" type="password" autocomplete="new-password" minlength="8" required>
            <span class="hint">At least 8 characters with one letter and one digit.</span></div>
          <button class="btn btn-primary btn-block" type="submit">Create account</button>
        </form>
        <div class="demo-box"><strong>Demo account</strong><br>Email <code>reader@bookworm.test</code>
          <p style="margin:8px 0 0">The password is in <code>local_docs/run/demo-password.txt</code> on the machine that started the store. Set <code>DEMO_PASSWORD</code> before start to choose one. The account starts with 500 gift points and a $250.00 wallet.</p></div>
      </section>
    </div>`;
    app.querySelector('[role="tab"][aria-selected="true"]').focus();
  }

  async function submitAuth(form, kind) {
    const box = document.getElementById("auth-error");
    box.innerHTML = "";
    const fd = new FormData(form);
    const body = kind === "login"
      ? { email: String(fd.get("email") || "").trim(), password: String(fd.get("password") || "") }
      : { displayName: String(fd.get("displayName") || "").trim(), email: String(fd.get("email") || "").trim(), password: String(fd.get("password") || "") };
    const button = form.querySelector("button[type=submit]");
    button.disabled = true;
    button.textContent = kind === "login" ? "Signing in..." : "Creating account...";
    try {
      const data = await api(`/api/session/${kind === "login" ? "login" : "register"}`, { method: "POST", body });
      state.me = data;
      state.cartCount = data.cartCount;
      updateHeader();
      toast(kind === "login" ? "Signed in." : "Account created.");
      const next = currentRoute().params.get("next");
      location.hash = next ? (next.startsWith("#") ? next : `#${next}`) : "#/";
    } catch (err) {
      let html = `<div class="form-error" role="alert">${esc(err.message)}`;
      if (err.errors && err.errors.length) {
        html += `<ul>${err.errors.map((e) => `<li>${esc(e.field)}: ${esc(e.message)}</li>`).join("")}</ul>`;
      }
      box.innerHTML = html + "</div>";
      button.disabled = false;
      button.textContent = kind === "login" ? "Sign in" : "Create account";
    }
  }

  async function renderAccount() {
    document.title = "Your account · Book Worm";
    if (!state.me || state.me.customer.guest) {
      requireLogin("#/account");
      return;
    }
    const c = state.me.customer;
    app.innerHTML = `<div class="page-head"><p class="eyebrow">Account</p><h1>Hello, ${esc(c.displayName)}</h1>
      <p>${esc(c.email)}</p></div>
      <div class="account-grid">
        <div class="account-card"><div class="label">Gift points</div><div class="value">${c.availablePoints}</div><p class="note">100 points = $1.00 at checkout. You earn 1 point per $1.00 paid.</p></div>
        <div class="account-card"><div class="label">Wallet</div><div class="value">${money(c.walletCents)}</div><p class="note">Wallet payments are debited in the same transaction that confirms the order.</p></div>
        <div class="account-card"><div class="label">In the cart</div><div class="value">${state.me.cartCount}</div><p class="note">Books stay in the cart until an order is paid.</p></div>
      </div>
      <div class="order-actions">
        <a class="btn btn-primary" href="#/orders">My orders</a>
        <a class="btn btn-secondary" href="#/wishlist">My wishlist</a>
        <a class="btn btn-secondary" href="#/cart">Shopping cart</a>
        <button class="btn btn-ghost" type="button" data-action="logout">Sign out</button>
      </div>`;
    document.getElementById("main").focus();
  }

  async function logout() {
    try { await api("/api/session", { method: "DELETE" }); } catch (e) { /* the cookie is cleared locally below */ }
    state.me = null;
    state.cartCount = 0;
    await loadSession(true);
    toast("Signed out.");
    location.hash = "#/";
  }

  // ---------------------------------------------------------------- actions

  async function addToCart(bookId, button) {
    if (button) button.disabled = true;
    try {
      const cart = await api("/api/cart/items", { method: "POST", body: { bookId: Number(bookId), quantity: 1 } });
      state.cartCount = cart.itemCount;
      await loadSession(false);
      toast("Added to your cart.");
    } catch (err) {
      toast(err.message, true);
    } finally {
      if (button) button.disabled = false;
    }
  }

  async function toggleWishlist(bookId, button) {
    if (!state.me || state.me.customer.guest) {
      requireLogin(location.hash.replace(/^#/, ""));
      return;
    }
    const inList = button && button.dataset.in === "true";
    try {
      await api(`/api/wishlist/${bookId}`, { method: inList ? "DELETE" : "POST" });
      if (button) {
        button.dataset.in = String(!inList);
        button.textContent = inList ? "Add to wishlist" : "In wishlist";
      }
      await loadSession(false);
      toast(inList ? "Removed from the wishlist." : "Saved to the wishlist.");
    } catch (err) { toast(err.message, true); }
  }

  document.addEventListener("click", async (event) => {
    const target = event.target.closest("[data-action]");
    if (target) {
      const action = target.dataset.action;
      if (action === "add") { await addToCart(target.dataset.bookId, target); return; }
      if (action === "category") {
        state.filters.category = target.dataset.category || "";
        state.resultSize = 9;
        await refreshResults();
        return;
      }
      if (action === "clear-filters") {
        state.filters = { category: "", q: "", language: "", format: "", price: "", sort: "relevance" };
        const form = document.getElementById("filter-form");
        if (form) form.reset();
        await refreshResults();
        return;
      }
      if (action === "more") { state.resultSize += 9; await refreshResults(); return; }
      if (action === "wishlist") { await toggleWishlist(target.dataset.bookId, target); return; }
      if (action === "remove-wish") {
        try { await api(`/api/wishlist/${target.dataset.bookId}`, { method: "DELETE" }); await loadSession(false); await renderWishlist(); toast("Removed from the wishlist."); }
        catch (err) { toast(err.message, true); }
        return;
      }
      if (action === "qty") { await changeQuantity(target.dataset.bookId, target.dataset.delta); return; }
      if (action === "remove-line") { await removeLine(target.dataset.bookId); return; }
      if (action === "apply-offer") { await applyOffer(); return; }
      if (action === "pay-now") { await payNow(); return; }
      if (action === "pay-order") { await payOrder(target.dataset.orderId); return; }
      if (action === "cancel-order") { await cancelOrder(target.dataset.orderId); return; }
      if (action === "buy-again") { await buyAgain(target.dataset.orderId); return; }
      if (action === "close-overlay") {
        const wasPayment = Boolean(state.paymentOrder);
        closeOverlay();
        if (wasPayment) location.hash = "#/orders";
        return;
      }
      if (action === "continue-shopping") { closeOverlay(); location.hash = "#/"; return; }
      if (action === "view-orders") { closeOverlay(); return; }
      if (action === "logout") { await logout(); return; }
      if (action === "auth-tab") {
        state.loginTab = target.dataset.tab;
        renderLogin();
        return;
      }
    }
    const tab = event.target.closest("#pay-tabs [role=tab]");
    if (tab) { selectPaymentTab(tab.dataset.tab, false); return; }
  });

  document.addEventListener("submit", async (event) => {
    const form = event.target;
    if (form.id === "review-form") {
      event.preventDefault();
      const slug = form.dataset.slug;
      const rating = form.querySelector('input[name="rating"]:checked');
      const body = form.querySelector("#review-body").value.trim();
      const box = document.getElementById("review-error");
      if (!rating) { box.innerHTML = `<div class="form-error" role="alert">Choose a star rating.</div>`; return; }
      if (body.length < 10) { box.innerHTML = `<div class="form-error" role="alert">Write at least 10 characters.</div>`; return; }
      try {
        const reviews = await api(`/api/catalog/books/${encodeURIComponent(slug)}/reviews`, { method: "POST", body: { rating: Number(rating.value), body } });
        document.getElementById("review-list").innerHTML = reviewListHtml(reviews);
        const refreshed = await api(`/api/catalog/books/${encodeURIComponent(slug)}`);
        const rating = document.getElementById("book-rating");
        if (rating) {
          rating.innerHTML = `${stars(refreshed.book.rating, `${refreshed.book.rating.toFixed(1)} out of 5 from ${refreshed.book.ratingCount} reviews`)} <span class="note" id="book-rating-count">${refreshed.book.ratingCount} reviews</span>`;
        }
        form.reset();
        box.innerHTML = "";
        toast("Review published.");
      } catch (err) {
        box.innerHTML = `<div class="form-error" role="alert">${esc(err.message)}</div>`;
      }
      return;
    }
    if (form.id === "login-form") { event.preventDefault(); await submitAuth(form, "login"); return; }
    if (form.id === "register-form") { event.preventDefault(); await submitAuth(form, "register"); return; }
    if (form.id === "payment-form") { event.preventDefault(); await submitPayment(form); return; }
  });

  document.addEventListener("keydown", (event) => {
    if (event.key === "Escape") {
      if (overlayRoot.querySelector(".overlay")) {
        event.preventDefault();
        const wasPayment = Boolean(state.paymentOrder);
        closeOverlay();
        if (wasPayment) location.hash = "#/orders";
      }
      return;
    }
    if (overlayRoot.querySelector(".overlay")) trapFocus(event);
    const tab = event.target.closest('#pay-tabs [role=tab]');
    if (tab && ["ArrowDown", "ArrowUp", "ArrowRight", "ArrowLeft", "Home", "End"].includes(event.key)) {
      event.preventDefault();
      const tabs = Array.from(document.querySelectorAll("#pay-tabs [role=tab]"));
      const i = tabs.indexOf(tab);
      let next = i;
      if (event.key === "ArrowDown" || event.key === "ArrowRight") next = (i + 1) % tabs.length;
      if (event.key === "ArrowUp" || event.key === "ArrowLeft") next = (i - 1 + tabs.length) % tabs.length;
      if (event.key === "Home") next = 0;
      if (event.key === "End") next = tabs.length - 1;
      selectPaymentTab(tabs[next].dataset.tab, true);
    }
  });

  // ---------------------------------------------------------------- router

  async function route() {
    const { path, params } = currentRoute();
    const changed = state.lastPath !== path;
    state.lastPath = path;
    if (path === "/" || path === "") {
      await renderCatalog();
      const cat = params.get("category");
      if (cat && state.home) {
        state.filters.category = cat;
        await refreshResults();
      }
      return;
    }
    if (path.startsWith("/book/")) return renderDetail(decodeURIComponent(path.slice("/book/".length)));
    if (path === "/cart") {
      if (changed) {
        state.coupon = "";
        state.points = 0;
        state.quote = null;
      }
      return renderCart();
    }
    if (path === "/orders") return renderOrders();
    if (path === "/wishlist") return renderWishlist();
    if (path === "/login") return renderLogin();
    if (path === "/account") return renderAccount();
    app.innerHTML = `<div class="empty-state"><h1>Page not found</h1><p>The page ${esc(path)} does not exist.</p><a class="btn btn-primary" href="#/">Back to the shelf</a></div>`;
  }

  async function boot() {
    try {
      await loadSession(true);
    } catch (err) {
      toast("Could not start a session. Check that the server and database are running.", true);
    }
    if (!location.hash) history.replaceState(null, "", "#/");
    window.addEventListener("hashchange", route);
    await route();
  }

  boot();
})();
