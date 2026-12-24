import { test } from "node:test";
import assert from "node:assert/strict";
import {
  blockStatus, creditUsage, findLockedSite, lastReset, lockSite, nextEvent, nextReset, normalizeDomain,
  removeSite, saveSite, secondsUntilLimit, setResetTime, settle,
} from "../src/limits.js";

const at = (hour, minute = 0, day = 10) => new Date(2026, 10, day, hour, minute).getTime();
const DOMAIN = "instagram.com";
const base = { daily: 3600, continuous: 1200, breakSeconds: 3600, idleTimeout: 60, awayRefill: 3600 };

function lockedState(overrides = {}, resetTime = "00:00") {
  const config = lockSite(saveSite({ resetTime, sites: {} }, DOMAIN, { ...base, ...overrides }), DOMAIN);
  const usage = { dayStart: 0, active: null, sites: {} };
  settle(config, usage, at(9));
  return { config, usage };
}

// Uses the site for `seconds` starting at `start`, checking in every minute. Returns the end time.
function use(config, usage, seconds, start) {
  let now = start;
  for (let left = seconds; left > 0; left -= 60) {
    usage.active = { domain: DOMAIN, since: now };
    now += Math.min(60, left) * 1000;
    creditUsage(config, usage, now);
  }
  return now;
}

test("daily reset boundaries follow the configured time", () => {
  assert.equal(lastReset(at(3), "04:00"), at(4, 0, 9));
  assert.equal(lastReset(at(5), "04:00"), at(4));
  assert.equal(nextReset(at(3), "04:00"), at(4));
  assert.equal(nextReset(at(5), "04:00"), at(4, 0, 11));
});

test("reaching the continuous limit starts a break and clears the session", () => {
  const { config, usage } = lockedState();
  const end = use(config, usage, 1200, at(9));
  assert.equal(end, at(9, 20));
  assert.equal(usage.sites[DOMAIN].continuous, 0);
  assert.equal(usage.sites[DOMAIN].daily, 1200);
  assert.deepEqual(blockStatus(config, usage, DOMAIN, end), { reason: "break", until: at(10, 20) });
});

test("a finished break unblocks the site but does not restore the daily allowance", () => {
  const { config, usage } = lockedState();
  use(config, usage, 1200, at(9));
  settle(config, usage, at(10, 20));
  assert.equal(blockStatus(config, usage, DOMAIN, at(10, 20)), null);
  assert.equal(usage.sites[DOMAIN].daily, 1200);
});

test("reaching the daily limit blocks until the next reset, which restores the allowance", () => {
  const { config, usage } = lockedState({ daily: 600, continuous: null });
  const end = use(config, usage, 600, at(9));
  assert.deepEqual(blockStatus(config, usage, DOMAIN, end), { reason: "daily", until: at(0, 0, 11) });
  settle(config, usage, at(0, 0, 11));
  assert.equal(usage.sites[DOMAIN].daily, 0);
  assert.equal(blockStatus(config, usage, DOMAIN, at(0, 0, 11)), null);
});

test("a break keeps running across the daily reset", () => {
  const { config, usage } = lockedState({ continuous: 60, breakSeconds: 7200 });
  const end = use(config, usage, 60, at(23, 30));
  settle(config, usage, at(0, 5, 11));
  assert.equal(usage.sites[DOMAIN].daily, 0);
  assert.deepEqual(blockStatus(config, usage, DOMAIN, at(0, 5, 11)), { reason: "break", until: end + 7200 * 1000 });
});

test("an unfinished session refills only after the away time", () => {
  const { config, usage } = lockedState();
  const end = use(config, usage, 300, at(9));
  settle(config, usage, end + 3599 * 1000);
  assert.equal(usage.sites[DOMAIN].continuous, 300);
  settle(config, usage, end + 3600 * 1000);
  assert.equal(usage.sites[DOMAIN].continuous, 0);
});

test("crediting is capped and never negative, so sleep and clock jumps add little", () => {
  const { config, usage } = lockedState();
  usage.active = { domain: DOMAIN, since: at(9) };
  creditUsage(config, usage, at(10));
  assert.equal(usage.sites[DOMAIN].daily, 90);
  usage.active = { domain: DOMAIN, since: at(12) };
  creditUsage(config, usage, at(11));
  assert.equal(usage.sites[DOMAIN].daily, 90);
});

test("seconds until a limit is the nearer of the enabled limits", () => {
  const { config, usage } = lockedState();
  assert.equal(secondsUntilLimit(config.sites[DOMAIN], usage.sites[DOMAIN]), 1200);
  usage.sites[DOMAIN].daily = 3500;
  assert.equal(secondsUntilLimit(config.sites[DOMAIN], usage.sites[DOMAIN]), 100);
});

test("the next event is the active site's limit or the end of a block", () => {
  const { config, usage } = lockedState();
  assert.equal(nextEvent(config, usage, at(9)), null);
  usage.active = { domain: DOMAIN, since: at(9) };
  assert.equal(nextEvent(config, usage, at(9)), at(9) + 1200 * 1000);
  usage.active = null;
  usage.sites[DOMAIN].breakUntil = at(10);
  assert.equal(nextEvent(config, usage, at(9)), at(10));
});

test("domains are normalized and invalid ones rejected", () => {
  assert.equal(normalizeDomain("https://www.Instagram.com/reels/"), "instagram.com");
  assert.equal(normalizeDomain("  m.youtube.com "), "m.youtube.com");
  assert.equal(normalizeDomain("localhost"), null);
  assert.equal(normalizeDomain("not a site"), null);
});

test("subdomains match a locked site, look-alike domains and unlocked sites do not", () => {
  const { config } = lockedState();
  assert.equal(findLockedSite(config, "www.instagram.com"), DOMAIN);
  assert.equal(findLockedSite(config, "notinstagram.com"), undefined);
  const draft = saveSite(config, "reddit.com", base);
  assert.equal(findLockedSite(draft, "reddit.com"), undefined);
});

test("saving a site validates settings and rejects overlapping domains", () => {
  const empty = { resetTime: "00:00", sites: {} };
  assert.throws(() => saveSite(empty, DOMAIN, { ...base, daily: null, continuous: null }), /at least one limit/);
  assert.throws(() => saveSite(empty, DOMAIN, { ...base, idleTimeout: 5 }), /15 s/);
  assert.throws(() => saveSite(empty, "nonsense", base), /valid website/);
  const config = saveSite(empty, DOMAIN, base);
  assert.throws(() => saveSite(config, "m.instagram.com", base), /overlaps instagram.com/);
  const edited = saveSite(config, DOMAIN, { ...base, daily: 1800 });
  assert.equal(edited.sites[DOMAIN].daily, 1800);
});

test("locked sites cannot be replaced, removed or relocked", () => {
  const { config } = lockedState();
  assert.throws(() => saveSite(config, DOMAIN, base), /locked/);
  assert.throws(() => removeSite(config, DOMAIN), /locked/);
  assert.throws(() => lockSite(config, DOMAIN), /locked/);
});

test("the reset time can change only until the first site is locked", () => {
  const draft = saveSite({ resetTime: "00:00", sites: {} }, DOMAIN, base);
  assert.equal(setResetTime(draft, "04:00").resetTime, "04:00");
  assert.throws(() => setResetTime(draft, "25:00"), /valid reset time/);
  assert.throws(() => setResetTime(lockSite(draft, DOMAIN), "04:00"), /locked/);
});
