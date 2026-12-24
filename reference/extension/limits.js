// Pure logic with no browser APIs, so it can be unit-tested with Node.
//
// config = { resetTime: "HH:MM", sites: { [domain]: { daily, continuous, breakSeconds, idleTimeout, awayRefill, locked } } }
// usage  = { dayStart, active: { domain, since } | null, sites: { [domain]: { daily, continuous, breakUntil, lastActive } } }
// Durations are in seconds, timestamps in milliseconds. daily/continuous are null when that limit is off.

// Longest gap credited as usage between two checks. Covers sleep, crashes and clock jumps.
const MAX_CREDIT_SECONDS = 90;

// ---- Daily reset boundaries

function boundary(now, resetTime, dayOffset) {
  const [hours, minutes] = resetTime.split(":").map(Number);
  const date = new Date(now);
  date.setHours(hours, minutes, 0, 0);
  date.setDate(date.getDate() + dayOffset);
  return date.getTime();
}

export function lastReset(now, resetTime) {
  const today = boundary(now, resetTime, 0);
  return today <= now ? today : boundary(now, resetTime, -1);
}

export function nextReset(now, resetTime) {
  const today = boundary(now, resetTime, 0);
  return today > now ? today : boundary(now, resetTime, 1);
}

// ---- Domains

export function normalizeDomain(input) {
  const text = input.trim().toLowerCase();
  let hostname;
  try {
    hostname = new URL(text.includes("://") ? text : `https://${text}`).hostname;
  } catch {
    return null;
  }
  hostname = hostname.replace(/^www\./, "");
  return /^([a-z0-9-]+\.)+[a-z0-9-]+$/.test(hostname) ? hostname : null;
}

const overlaps = (a, b) => a === b || a.endsWith(`.${b}`) || b.endsWith(`.${a}`);

export const lockedDomains = (config) => Object.keys(config.sites).filter((domain) => config.sites[domain].locked);

export function findLockedSite(config, hostname) {
  return lockedDomains(config).find((domain) => hostname === domain || hostname.endsWith(`.${domain}`));
}

// ---- Config edits (return a new config, throw when a rule is broken)

function validateSettings(settings) {
  const positive = (value) => Number.isInteger(value) && value > 0;
  const valid =
    (settings.daily === null || positive(settings.daily)) &&
    (settings.continuous === null || positive(settings.continuous)) &&
    (settings.daily !== null || settings.continuous !== null) &&
    positive(settings.breakSeconds) &&
    Number.isInteger(settings.idleTimeout) && settings.idleTimeout >= 15 &&
    Number.isInteger(settings.awayRefill) && settings.awayRefill >= 60;
  if (!valid) {
    throw new Error("Use whole numbers, turn on at least one limit, and set idle timeout to 15 s or more and away-refill to 1 min or more.");
  }
  const { daily, continuous, breakSeconds, idleTimeout, awayRefill } = settings;
  return { daily, continuous, breakSeconds, idleTimeout, awayRefill };
}

function requireUnlocked(config, domain) {
  if (!Object.hasOwn(config.sites, domain)) throw new Error(`${domain} is not in the list.`);
  if (config.sites[domain].locked) throw new Error(`${domain} is locked.`);
}

// Adds a site, or replaces an unlocked one with the same domain.
export function saveSite(config, input, settings) {
  const domain = normalizeDomain(input);
  if (!domain) throw new Error("Enter a valid website, like instagram.com.");
  const clash = Object.keys(config.sites).find(
    (existing) => overlaps(existing, domain) && (existing !== domain || config.sites[existing].locked),
  );
  if (clash === domain) throw new Error(`${domain} is locked.`);
  if (clash) throw new Error(`${domain} overlaps ${clash}, which is already in the list.`);
  const site = { ...validateSettings(settings), locked: false };
  return { ...config, sites: { ...config.sites, [domain]: site } };
}

export function removeSite(config, domain) {
  requireUnlocked(config, domain);
  const sites = { ...config.sites };
  delete sites[domain];
  return { ...config, sites };
}

export function lockSite(config, domain) {
  requireUnlocked(config, domain);
  return { ...config, sites: { ...config.sites, [domain]: { ...config.sites[domain], locked: true } } };
}

export function setResetTime(config, time) {
  if (lockedDomains(config).length > 0) throw new Error("The reset time is locked once a website is activated.");
  if (!/^([01]\d|2[0-3]):[0-5]\d$/.test(time)) throw new Error("Enter a valid reset time.");
  return { ...config, resetTime: time };
}

// ---- Usage accounting

export function remaining(site, siteUsage) {
  return {
    daily: site.daily === null ? null : Math.max(0, site.daily - siteUsage.daily),
    continuous: site.continuous === null ? null : Math.max(0, site.continuous - siteUsage.continuous),
  };
}

export function secondsUntilLimit(site, siteUsage) {
  const { daily, continuous } = remaining(site, siteUsage);
  return Math.min(daily ?? Infinity, continuous ?? Infinity);
}

// Adds the time since the active interval started to that site. Starts a break when the continuous limit is hit.
export function creditUsage(config, usage, now) {
  if (!usage.active) return;
  const { domain, since } = usage.active;
  const site = config.sites[domain];
  const siteUsage = usage.sites[domain];
  const seconds = Math.min(Math.max((now - since) / 1000, 0), MAX_CREDIT_SECONDS);
  siteUsage.daily += seconds;
  siteUsage.lastActive = now;
  if (site.continuous === null) return;
  siteUsage.continuous += seconds;
  if (siteUsage.continuous >= site.continuous) {
    siteUsage.continuous = 0;
    siteUsage.breakUntil = now + site.breakSeconds * 1000;
  }
}

// Applies time-based changes: daily reset, finished breaks and the away refill.
export function settle(config, usage, now) {
  const dayStart = lastReset(now, config.resetTime);
  const newDay = usage.dayStart < dayStart;
  if (newDay) usage.dayStart = dayStart;
  for (const domain of lockedDomains(config)) {
    const site = config.sites[domain];
    const siteUsage = (usage.sites[domain] ??= { daily: 0, continuous: 0, breakUntil: 0, lastActive: 0 });
    if (newDay) siteUsage.daily = 0;
    if (siteUsage.breakUntil <= now) siteUsage.breakUntil = 0;
    if (siteUsage.continuous > 0 && now - siteUsage.lastActive >= site.awayRefill * 1000) siteUsage.continuous = 0;
  }
}

// Returns null when the site is usable, otherwise why it is blocked and until when.
export function blockStatus(config, usage, domain, now) {
  const site = config.sites[domain];
  const siteUsage = usage.sites[domain];
  if (site.daily !== null && siteUsage.daily >= site.daily) {
    return { reason: "daily", until: nextReset(now, config.resetTime) };
  }
  if (siteUsage.breakUntil > now) return { reason: "break", until: siteUsage.breakUntil };
  return null;
}

// Earliest moment the state needs re-checking: a block ending or the active site reaching a limit.
export function nextEvent(config, usage, now) {
  const times = [];
  for (const domain of lockedDomains(config)) {
    const status = blockStatus(config, usage, domain, now);
    if (status) times.push(status.until);
    else if (usage.active?.domain === domain) {
      times.push(now + secondsUntilLimit(config.sites[domain], usage.sites[domain]) * 1000);
    }
  }
  return times.length ? Math.min(...times) : null;
}
