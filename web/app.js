const api = "https://hacker-news.firebaseio.com/v0/";
const hn = "https://news.ycombinator.com/";
const storyPageSize = 20;
const commentPageSize = 12;
const allowedTags = new Set(["A", "P", "BR", "I", "EM", "B", "STRONG", "PRE", "CODE", "BLOCKQUOTE"]);
const discardTags = new Set(["SCRIPT", "STYLE", "TEMPLATE", "IFRAME", "OBJECT"]);
const byId = id => document.getElementById(id);
const feed = byId("feed");
const discussion = byId("discussion");
const stories = byId("stories");
const moreStories = byId("more-stories");
const feedStatus = byId("feed-status");
const discussionTitle = byId("discussion-title");
const discussionStatus = byId("discussion-status");
const discussionBody = byId("discussion-body");
const threads = byId("threads");
const categories = [...document.querySelectorAll("[data-feed]")];
const relativeTime = new Intl.RelativeTimeFormat("en", { numeric: "auto" });
let feedState;
let discussionRequest;
let activeDiscussion;
let feedScroll = 0;
let returnLink;

function el(tag, className, text) {
  const node = document.createElement(tag);
  if (className) node.className = className;
  if (text != null) node.textContent = text;
  return node;
}

function webUrl(value, base) {
  try {
    const url = new URL(value, base);
    return ["http:", "https:"].includes(url.protocol) && !url.username && !url.password ? url : null;
  } catch {
    return null;
  }
}

function externalLink(url, text) {
  const link = el("a", "", text);
  link.href = url;
  link.target = "_blank";
  link.rel = "noopener noreferrer";
  return link;
}

function sanitizedHtml(html) {
  const template = el("template");
  template.innerHTML = html;
  const fragment = document.createDocumentFragment();

  function copyChildren(source, target) {
    for (const child of source.childNodes) {
      if (child.nodeType === Node.TEXT_NODE) {
        target.append(document.createTextNode(child.data));
      } else if (child.namespaceURI === "http://www.w3.org/1999/xhtml" && !discardTags.has(child.tagName)) {
        if (!allowedTags.has(child.tagName)) {
          copyChildren(child, target);
          continue;
        }
        const href = child.tagName === "A" && child.getAttribute("href");
        const url = href ? webUrl(href, hn) : null;
        const clean = child.tagName === "A" ? (url ? externalLink(url) : el("span")) : el(child.localName);
        copyChildren(child, clean);
        target.append(clean);
      }
    }
  }

  copyChildren(template.content, fragment);
  return fragment;
}

async function getJson(path, signal) {
  const timeoutMs = 15000;
  let requestSignal;
  let cleanup;
  if (typeof AbortSignal.any === "function" && typeof AbortSignal.timeout === "function") {
    requestSignal = AbortSignal.any([signal, AbortSignal.timeout(timeoutMs)]);
  } else {
    const controller = new AbortController();
    const onAbort = () => controller.abort(signal.reason);
    if (signal.aborted) onAbort();
    else signal.addEventListener("abort", onAbort, { once: true });
    const timer = setTimeout(() => controller.abort(new DOMException("Request timed out", "TimeoutError")), timeoutMs);
    requestSignal = controller.signal;
    cleanup = () => {
      clearTimeout(timer);
      signal.removeEventListener("abort", onAbort);
    };
  }

  try {
    const response = await fetch(api + path, { signal: requestSignal });
    if (!response.ok) throw new Error("Hacker News is unavailable");
    return await response.json();
  } finally {
    cleanup?.();
  }
}

function getItem(id, signal) {
  return getJson("item/" + id + ".json", signal);
}

function timeLabel(seconds) {
  const delta = seconds - Date.now() / 1000;
  const units = [["year", 31536000], ["month", 2592000], ["day", 86400], ["hour", 3600], ["minute", 60]];
  const unit = units.find(([, duration]) => Math.abs(delta) >= duration);
  const date = new Date(seconds * 1000);
  const label = el("time", "", unit ? relativeTime.format(Math.trunc(delta / unit[1]), unit[0]) : "Just now");
  label.dateTime = date.toISOString();
  label.title = date.toLocaleString();
  return label;
}

function quantity(count, noun) {
  return count + " " + noun + (count === 1 ? "" : "s");
}

function addMetadata(meta, item) {
  if (Number.isFinite(item.score)) meta.append(el("span", "", quantity(item.score, "point")));
  if (item.by) meta.append(el("span", "", item.by));
  if (Number.isFinite(item.time)) meta.append(timeLabel(item.time));
}

function renderStory(item, rank) {
  const row = el("li", "story");
  const badge = el("span", "rank", String(rank).padStart(2, "0"));
  badge.setAttribute("aria-hidden", "true");
  const content = el("div");
  const heading = el("h2");
  const meta = el("div", "metadata");
  const comments = el("a", "", quantity(item.descendants ?? 0, "comment"));
  comments.href = "#story-" + item.id;
  const url = webUrl(item.url);
  const title = url ? externalLink(url, item.title) : el("a", "", item.title);
  if (!url) title.href = comments.href;
  heading.append(title);
  if (url) meta.append(el("span", "", url.hostname.replace(/^www\./, "")));
  addMetadata(meta, item);
  meta.append(comments);
  content.append(heading, meta);
  row.append(badge, content);
  return row;
}

async function loadStories(state = feedState) {
  if (state.loading) return;
  state.loading = true;
  moreStories.disabled = true;
  moreStories.textContent = "Load more stories";
  feedStatus.textContent = "Loading stories…";
  const signal = state.controller.signal;
  try {
    state.ids ??= await getJson(state.category + "stories.json", signal);
    while (state.cursor < state.ids.length) {
      const ids = state.ids.slice(state.cursor, state.cursor + storyPageSize);
      const batch = await Promise.all(ids.map(id => getItem(id, signal)));
      if (signal.aborted) return;
      state.cursor += ids.length;
      const visible = batch.filter(item => item?.title && !item.deleted && !item.dead);
      for (const item of visible) stories.append(renderStory(item, stories.childElementCount + 1));
      if (visible.length) break;
    }
    moreStories.hidden = state.cursor >= state.ids.length;
    feedStatus.textContent = !stories.childElementCount ? "No stories in this feed." :
      moreStories.hidden ? "You’ve reached the end of this feed." : "";
  } catch {
    if (signal.aborted) return;
    feedStatus.textContent = "Couldn’t load stories. Check your connection and try again.";
    moreStories.textContent = "Try again";
    moreStories.hidden = false;
  } finally {
    if (!signal.aborted) {
      state.loading = false;
      moreStories.disabled = false;
    }
  }
}

function selectFeed(button) {
  if (button.dataset.feed === feedState?.category) return;
  feedState?.controller.abort();
  for (const category of categories) category.setAttribute("aria-pressed", String(category === button));
  stories.replaceChildren();
  stories.setAttribute("aria-label", button.textContent + " stories");
  moreStories.hidden = true;
  feedState = { category: button.dataset.feed, controller: new AbortController(), cursor: 0, loading: false };
  void loadStories();
}

function renderComment(item, signal) {
  const comment = el("li", "comment");
  const meta = el("div", "metadata");
  meta.append(el("span", "comment-author", item.by ?? "Unknown author"));
  if (Number.isFinite(item.time)) meta.append(timeLabel(item.time));
  const body = el("div", "prose");
  if (item.deleted || item.dead) body.textContent = item.deleted ? "[Deleted]" : "[Unavailable]";
  else body.append(sanitizedHtml(item.text ?? ""));
  comment.append(meta, body);
  if (item.kids?.length) {
    const replies = el("div", "replies");
    comment.append(replies);
    renderCommentGroup(replies, item.kids, signal, false);
  }
  return comment;
}

function renderCommentGroup(container, ids, signal, root) {
  if (!ids.length) return;
  const list = el("ol", "comment-list");
  const status = el("p", "metadata");
  status.setAttribute("role", "status");
  const replies = ids.length === 1 ? "1 reply" : ids.length + " replies";
  const more = el("button", "secondary", root ? "Load more comments" : "Show " + replies);
  more.type = "button";
  container.append(list, status, more);
  let offset = 0;

  async function load() {
    more.disabled = true;
    status.textContent = "Loading comments…";
    try {
      const batch = ids.slice(offset, offset + commentPageSize);
      const items = await Promise.all(batch.map(id => getItem(id, signal)));
      if (signal.aborted) return;
      offset += batch.length;
      list.append(...items.filter(Boolean).map(item => renderComment(item, signal)));
      more.hidden = offset >= ids.length;
      more.textContent = root ? "Load more comments" : "Load more replies";
      status.textContent = list.childElementCount ? "" : "No comments available.";
    } catch {
      if (signal.aborted) return;
      status.textContent = "Couldn’t load comments. Check your connection and try again.";
      more.textContent = "Try again";
    } finally {
      if (!signal.aborted) more.disabled = false;
    }
  }

  more.addEventListener("click", load);
  if (root) void load();
}

async function openDiscussion(id) {
  discussionRequest?.abort();
  discussionRequest = new AbortController();
  const signal = discussionRequest.signal;
  const meta = byId("discussion-meta");
  discussionTitle.textContent = "Discussion";
  meta.replaceChildren();
  discussionBody.replaceChildren();
  discussionBody.hidden = true;
  threads.replaceChildren();
  discussionStatus.textContent = "Loading discussion…";
  window.scrollTo(0, 0);
  discussionTitle.focus({ preventScroll: true });

  try {
    const item = await getItem(id, signal);
    if (signal.aborted) return;
    if (!item?.title || item.deleted || item.dead) {
      discussionStatus.textContent = "This discussion is unavailable.";
      return;
    }
    discussionTitle.textContent = item.title;
    addMetadata(meta, item);
    meta.append(externalLink(hn + "item?id=" + id, "Open on Hacker News"));
    if (item.text) {
      discussionBody.append(sanitizedHtml(item.text));
      discussionBody.hidden = false;
    }
    discussionStatus.textContent = item.kids?.length ? "" : "No comments yet.";
    renderCommentGroup(threads, item.kids ?? [], signal, true);
  } catch {
    if (signal.aborted) return;
    discussionStatus.textContent = "Couldn’t load this discussion.";
    const retry = el("button", "secondary", "Try again");
    retry.type = "button";
    retry.addEventListener("click", () => void openDiscussion(id));
    threads.append(retry);
  }
}

function route() {
  const id = /^#story-(\d+)$/.exec(window.location.hash)?.[1];
  if (id) {
    if (id === activeDiscussion) return;
    activeDiscussion = id;
    if (!feed.hidden) {
      feedScroll = window.scrollY;
      returnLink = stories.contains(document.activeElement) ? document.activeElement : null;
    }
    feed.hidden = true;
    discussion.hidden = false;
    void openDiscussion(id);
  } else if (!discussion.hidden) {
    activeDiscussion = null;
    discussionRequest?.abort();
    discussion.hidden = true;
    feed.hidden = false;
    (returnLink ?? categories.find(button => button.dataset.feed === feedState.category)).focus({ preventScroll: true });
    window.scrollTo(0, feedScroll);
  }
}

window.addEventListener("hashchange", route);
window.addEventListener("popstate", route);
window.history.scrollRestoration = "manual";
stories.addEventListener("click", event => {
  const link = event.target.closest('a[href^="#story-"]');
  if (!link || event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
  event.preventDefault();
  history.pushState({ fromFeed: true }, "", link.hash);
  route();
});
byId("back").addEventListener("click", event => {
  event.preventDefault();
  if (history.state?.fromFeed) history.back();
  else {
    history.replaceState(null, "", window.location.pathname + window.location.search);
    route();
  }
});
for (const button of categories) button.addEventListener("click", () => selectFeed(button));
moreStories.addEventListener("click", () => void loadStories());
selectFeed(categories[0]);
route();
