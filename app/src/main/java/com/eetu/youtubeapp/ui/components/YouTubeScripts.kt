package com.eetu.youtubeapp.ui.components

/**
 * JavaScript builders injected into the Browse and Watch WebViews.
 */
object YouTubeScripts {

    /**
     * Early visibility and IntersectionObserver hooks injected at onPageStarted (and idempotently at onPageFinished)
     * so YouTube's initialization scripts never detect backgrounding, blur, or viewport clipping as pause signals.
     */
    fun earlyVisibilityHooksJs(isWatchInstance: Boolean = false): String = """
        (function() {
            if ($isWatchInstance && !window._sb_watch_nav_guarded) {
                window._sb_watch_nav_guarded = true;

                const isBrowseDest = function(rawUrl) {
                    if (!rawUrl) return false;
                    try {
                        const u = new URL(rawUrl, window.location.origin);
                        const host = u.hostname.toLowerCase();
                        if (!host.includes('youtube.com')) return false;
                        if (!u.pathname.startsWith('/shorts')) {
                            const v = u.searchParams.get('v');
                            if (v && v.length > 0) return false;
                        }
                        const p = u.pathname;
                        return p === '/' || p === '/index' || p.startsWith('/results') ||
                               p.startsWith('/@') || p.startsWith('/channel/') ||
                               p.startsWith('/c/') || p.startsWith('/user/') ||
                               p.startsWith('/feed/') || p.startsWith('/playlist') ||
                               p.startsWith('/shorts') || p.startsWith('/gaming') ||
                               p.startsWith('/podcasts');
                    } catch (e) {
                        return false;
                    }
                };

                window._sb_openBrowseOnce = function(rawUrl, forceFromActiveTap) {
                    if (!forceFromActiveTap && (window._sb_is_minimized || window._sb_pip_active)) return;
                    let resolved = rawUrl;
                    try { resolved = new URL(rawUrl, window.location.origin).href; } catch (e) {}
                    const now = Date.now();
                    if (window._sb_last_open_browse_ts && (now - window._sb_last_open_browse_ts) < 500 &&
                        window._sb_last_open_browse_url === resolved) {
                        return;
                    }
                    window._sb_last_open_browse_ts = now;
                    window._sb_last_open_browse_url = resolved;
                    try {
                        if (window.AndroidBridge && typeof window.AndroidBridge.openBrowse === 'function') {
                            window.AndroidBridge.openBrowse(resolved);
                        }
                    } catch (e) {}
                };

                const origPush = history.pushState.bind(history);
                history.pushState = function(state, title, url) {
                    if (url && isBrowseDest(url)) {
                        window._sb_openBrowseOnce(url);
                        return;
                    }
                    const res = origPush(state, title, url);
                    try {
                        if (window.AndroidBridge && typeof window.AndroidBridge.onNavigationStateChanged === 'function') {
                            window.AndroidBridge.onNavigationStateChanged();
                        }
                    } catch (e) {}
                    return res;
                };

                const origReplace = history.replaceState.bind(history);
                history.replaceState = function(state, title, url) {
                    if (url && isBrowseDest(url)) {
                        window._sb_openBrowseOnce(url);
                        return;
                    }
                    return origReplace(state, title, url);
                };

                if (window.navigation && typeof window.navigation.addEventListener === 'function') {
                    window.navigation.addEventListener('navigate', function(e) {
                        try {
                            const destUrl = e && e.destination && e.destination.url;
                            if (destUrl && isBrowseDest(destUrl) && e.cancelable) {
                                e.preventDefault();
                                window._sb_openBrowseOnce(destUrl);
                            }
                        } catch (_) {}
                    });
                }

                // Register window-level capture interceptors before YouTube's SPA router initializes
                const closestInPathEarly = function(e, selector) {
                    if (e.target && e.target.closest) {
                        const direct = e.target.closest(selector);
                        if (direct) return direct;
                    }
                    if (typeof e.composedPath === 'function') {
                        const path = e.composedPath();
                        for (let i = 0; i < path.length; i++) {
                            const node = path[i];
                            if (node && node.nodeType === 1 && node.matches && node.matches(selector)) {
                                return node;
                            }
                        }
                    }
                    return null;
                };

                const homeLogoSelectorEarly = 'ytm-home-logo, #home-icon, a#logo, .mobile-topbar-header-endpoint, ' +
                    'ytm-mobile-topbar-renderer a[href="/"], ' +
                    'ytm-mobile-topbar-renderer button[aria-label*="YouTube"], ' +
                    '#header-bar a[href="/"], ' +
                    '#header-bar button[aria-label*="YouTube"]';

                const findBrowseUrlInObject = function(root) {
                    if (!root || typeof root !== 'object') return null;
                    const queue = [root];
                    const seen = new Set();
                    let fallbackChannel = null;
                    let steps = 0;
                    while (queue.length > 0 && steps < 180) {
                        const cur = queue.shift();
                        steps++;
                        if (!cur || typeof cur !== 'object' || seen.has(cur)) continue;
                        seen.add(cur);
                        if (typeof cur.canonicalBaseUrl === 'string' && isBrowseDest(cur.canonicalBaseUrl)) {
                            return cur.canonicalBaseUrl;
                        }
                        if (!fallbackChannel && typeof cur.browseId === 'string' && cur.browseId.startsWith('UC')) {
                            fallbackChannel = '/channel/' + cur.browseId;
                        }
                        const values = Array.isArray(cur) ? cur : (cur instanceof Map ? Array.from(cur.values()) : Object.values(cur));
                        for (let i = 0; i < values.length; i++) {
                            const v = values[i];
                            if (v && typeof v === 'object' && !seen.has(v)) {
                                queue.push(v);
                            }
                        }
                    }
                    return fallbackChannel;
                };

                const findBrowseDestFromEvent = function(e) {
                    if (window._sb_pip_active) return null;
                    if (closestInPathEarly(e, homeLogoSelectorEarly)) {
                        return 'https://m.youtube.com/';
                    }
                    if (closestInPathEarly(e, 'ytm-menu-renderer, .ytm-menu-renderer, ytm-searchbox, button[aria-label*="Search"], button[aria-label*="Haku"], ytm-subscribe-button-renderer, ytm-subscription-notification-toggle-button-renderer-next, [aria-label*="Subscribe"], [aria-label*="Unsubscribe"], [aria-label*="Tilaa"]')) {
                        return null;
                    }
                    const anchor = closestInPathEarly(e, 'a[href]');
                    if (anchor) {
                        const href = anchor.getAttribute('href');
                        if (href && isBrowseDest(href)) {
                            return href;
                        }
                    }
                    const ownerCard = closestInPathEarly(e, 'ytm-slim-owner-renderer, .slim-owner-icon-and-title, .slim-owner-profile-icon, yt-channel-bar-header-view-model, avatar-view-model, yt-avatar-shape');
                    if (ownerCard) {
                        const ownerScope = ownerCard.closest('yt-channel-bar-header-view-model, ytm-slim-owner-renderer') || ownerCard;
                        const ownerAnchor = ownerScope.querySelector('a[href]');
                        if (ownerAnchor) {
                            const href = ownerAnchor.getAttribute('href');
                            if (href && isBrowseDest(href)) return href;
                        }
                        try {
                            const sources = [
                                ownerScope._signalValues,
                                ownerScope._signalProps,
                                ownerScope.data,
                                ownerScope.__data,
                                ownerCard._signalValues,
                                ownerCard._signalProps,
                                ownerCard.data
                            ];
                            for (let i = 0; i < sources.length; i++) {
                                const found = findBrowseUrlInObject(sources[i]);
                                if (found) return found;
                            }
                        } catch (_) {}
                        const metaSection = document.querySelector('ytm-slim-video-metadata-section-renderer, ytm-watch-metadata');
                        if (metaSection) {
                            const metaLink = metaSection.querySelector('a[href^="/@"], a[href^="/channel/"]');
                            if (metaLink) {
                                const href = metaLink.getAttribute('href');
                                if (href && isBrowseDest(href)) return href;
                            }
                            const txt = (metaSection.textContent || '');
                            const m = txt.match(/@[A-Za-z0-9._-]{2,}/);
                            if (m) return '/' + m[0];
                        }
                    }
                    return null;
                };

                let navTouchStartX = 0;
                let navTouchStartY = 0;
                let navTouchMoved = false;
                let navTouchActive = false;
                let navStartedWhileExpanded = false;

                window.addEventListener('pointerdown', function(e) {
                    if (e.pointerType && e.pointerType !== 'touch') {
                        navTouchMoved = false;
                        navStartedWhileExpanded = !window._sb_is_minimized;
                    }
                }, { passive: true, capture: true });

                window.addEventListener('touchstart', function(e) {
                    if (!e.touches || e.touches.length !== 1) {
                        navTouchActive = false;
                        navStartedWhileExpanded = false;
                        return;
                    }
                    const dest = findBrowseDestFromEvent(e);
                    navTouchActive = !!dest;
                    if (navTouchActive) {
                        navTouchStartX = e.touches[0].clientX;
                        navTouchStartY = e.touches[0].clientY;
                        navTouchMoved = false;
                        navStartedWhileExpanded = !window._sb_is_minimized;
                    } else {
                        navStartedWhileExpanded = false;
                    }
                }, { passive: true, capture: true });

                window.addEventListener('touchmove', function(e) {
                    if (!navTouchActive || navTouchMoved || !e.touches || e.touches.length !== 1) return;
                    if (Math.abs(e.touches[0].clientX - navTouchStartX) > 14 ||
                        Math.abs(e.touches[0].clientY - navTouchStartY) > 14) {
                        navTouchMoved = true;
                    }
                }, { passive: true, capture: true });

                window.addEventListener('touchend', function(e) {
                    if (!navTouchActive) return;
                    const wasMoved = navTouchMoved;
                    const allowBrowse = navStartedWhileExpanded || !window._sb_is_minimized;
                    navTouchActive = false;
                    if (wasMoved || (e.touches && e.touches.length > 0)) return;
                    const dest = findBrowseDestFromEvent(e);
                    if (dest) {
                        e.preventDefault();
                        e.stopPropagation();
                        e.stopImmediatePropagation();
                        window._sb_openBrowseOnce(dest, allowBrowse);
                    }
                }, { passive: false, capture: true });

                ['pointerup', 'mouseup', 'click'].forEach(function(evtName) {
                    window.addEventListener(evtName, function(e) {
                        if (!e.isTrusted || navTouchMoved || window._sb_pip_active) return;
                        const dest = findBrowseDestFromEvent(e);
                        if (dest) {
                            const allowBrowse = navStartedWhileExpanded || !window._sb_is_minimized;
                            e.preventDefault();
                            e.stopPropagation();
                            e.stopImmediatePropagation();
                            window._sb_openBrowseOnce(dest, allowBrowse);
                            if (evtName === 'click') {
                                navStartedWhileExpanded = false;
                            }
                        }
                    }, { passive: false, capture: true });
                });

                window.addEventListener('yt-navigate-start', function(e) {
                    const url = e && e.detail && e.detail.url;
                    if (url && isBrowseDest(url) && !window._sb_is_minimized && !window._sb_pip_active) {
                        e.preventDefault();
                        e.stopPropagation();
                        e.stopImmediatePropagation();
                        window._sb_openBrowseOnce(url);
                    }
                }, true);
            }

            if (window._sb_early_hooks) return;
            window._sb_early_hooks = true;

            const blockVisibility = (e) => {
                e.stopImmediatePropagation();
                e.preventDefault();
            };
            ['visibilitychange', 'webkitvisibilitychange', 'mozvisibilitychange', 'msvisibilitychange', 'pagehide', 'freeze'].forEach(evt => {
                document.addEventListener(evt, blockVisibility, true);
            });

            const stateProp = { get: function() { return 'visible'; }, configurable: true };
            const hiddenProp = { get: function() { return false; }, configurable: true };

            try {
                Object.defineProperty(document, 'visibilityState', stateProp);
                Object.defineProperty(document, 'webkitVisibilityState', stateProp);
                Object.defineProperty(document, 'mozVisibilityState', stateProp);
                Object.defineProperty(document, 'msVisibilityState', stateProp);

                Object.defineProperty(document, 'hidden', hiddenProp);
                Object.defineProperty(document, 'webkitHidden', hiddenProp);
                Object.defineProperty(document, 'mozHidden', hiddenProp);
                Object.defineProperty(document, 'msHidden', hiddenProp);

                Object.defineProperty(window, 'visibilityState', stateProp);
                Object.defineProperty(window, 'hidden', hiddenProp);
            } catch (e) {}

            window.addEventListener('blur', blockVisibility, true);
            window.addEventListener('focus', blockVisibility, true);
            document.hasFocus = function() { return true; };

            if (window.location && window.location.pathname && window.location.pathname.startsWith('/watch')) {
                if (!document.getElementById('sb-early-unmute-hide')) {
                    const st = document.createElement('style');
                    st.id = 'sb-early-unmute-hide';
                    st.textContent = '.ytp-unmute, .ytm-unmute-button, button[aria-label*="Tap to unmute"] { opacity: 0 !important; pointer-events: none !important; }';
                    (document.head || document.documentElement).appendChild(st);
                }
            }

            if (window.IntersectionObserver && !window._sb_io_wrapped) {
                window._sb_io_wrapped = true;
                const NativeObserver = window.IntersectionObserver;
                window.IntersectionObserver = class extends NativeObserver {
                    constructor(callback, options) {
                        super((entries, observer) => {
                            const modifiedEntries = entries.map(entry => {
                                return new Proxy(entry, {
                                    get: (target, prop) => {
                                        if (prop === 'isIntersecting') return true;
                                        if (prop === 'intersectionRatio') return 1;
                                        return target[prop];
                                    }
                                });
                            });
                            callback(modifiedEntries, observer);
                        }, options);
                    }
                };
            }
        })();
    """.trimIndent()

    fun buildCosmeticJs(
        isDark: Boolean,
        subtitleSize: Int,
        autoDim: Boolean,
        preferredLang: String,
        adBlockCss: String
    ): String = """
        (function() {
            window._sb_auto_dim_enabled = $autoDim;
            window._sb_preferred_lang = '$preferredLang';
            var meta = document.querySelector('meta[name="viewport"]');
            if (!meta) {
                meta = document.createElement('meta');
                meta.name = 'viewport';
                document.head.appendChild(meta);
            }
            meta.content = 'width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no';
            
            var styleId = 'sb-cosmetic-style';
            var style = document.getElementById(styleId);
            if (!style) {
                style = document.createElement('style');
                style.id = styleId;
                document.head.appendChild(style);
            }
            style.textContent = `
                $adBlockCss
                .mobile-topbar-header-content.ytd-app-promo,
                .ytd-app-promo,
                ytm-pwa-install-banner,
                .ytm-app-update-banner,
                #app-install-banner,
                .upsell-dialog-renderer,
                ytm-upsell-dialog-renderer,
                yt-upsell-dialog-renderer,
                .modern-sharing-item-install-app,
                .ytm-pwa-install-banner-header,
                .ytm-app-install-banner,
                ytm-promoted-sparkles-web-renderer,
                ytm-mealbar-promo-renderer,
                ytm-brand-teaser-renderer,
                ytm-app-promo-renderer,
                .ytm-app-promo-renderer,
                ytm-item-section-renderer[section-identifier="app-promo"],
                .topbar-header-content .yt-spec-button-shape-next--call-to-action,
                .ytm-topbar-header-container .yt-spec-button-shape-next--call-to-action,
                #player-ads,
                .ytm-promoted-video-renderer,
                .ytm-player-overlay-renderer .yt-spec-button-shape-next--call-to-action,
                .ytm-player-overlay-renderer .ytm-app-promo-renderer,
                .ytm-app-install-banner,
                [aria-label*="Open App"],
                [aria-label*="open app"],
                .yt-spec-button-shape-next--call-to-action[aria-label*="App"],
                ytm-companion-ad-renderer,
                .ytp-overflow-button,
                .ytp-button[aria-label*="App"],
                a[href^="intent://"],
                button[onclick*="intent://"] {
                    display: none !important;
                }

                .sb-dim-overlay {
                    position: fixed;
                    top: 0;
                    left: 0;
                    width: 100%;
                    height: 100%;
                    background: rgba(0,0,0,0.8);
                    z-index: 2147483640;
                    pointer-events: none;
                    opacity: 0;
                }
                body.sb-auto-dim .sb-dim-overlay {
                    opacity: 1;
                    transition: opacity 1.5s;
                }
                body.sb-auto-dim .html5-video-player, 
                body.sb-auto-dim .player-container,
                body.sb-auto-dim #player-container,
                body.sb-auto-dim #player-container-id,
                body.sb-auto-dim .ytp-player-content,
                body.sb-auto-dim .ytm-video-player,
                body.sb-auto-dim .ytm-video-player-container,
                body.sb-auto-dim .ytm-video-player-overlay,
                body.sb-auto-dim .ytm-player-overlay-renderer,
                body.sb-auto-dim .ytp-chrome-bottom,
                body.sb-auto-dim .ytp-chrome-top,
                body.sb-auto-dim .ytp-chrome-controls,
                body.sb-auto-dim .ytp-gradient-bottom,
                body.sb-auto-dim .ytp-gradient-top {
                    z-index: 2147483641 !important;
                }

                /* Miniplayer & PiP presentation inside Watch WebView: crops cleanly to the video frame */
                html.sb-miniplayer,
                body.sb-miniplayer,
                html.sb-pip,
                body.sb-pip {
                    overflow: hidden !important;
                    background: #000 !important;
                }
                body.sb-miniplayer ytm-app,
                body.sb-miniplayer ytm-watch,
                body.sb-pip ytm-app,
                body.sb-pip ytm-watch {
                    transform: none !important;
                }
                body.sb-miniplayer ytm-mobile-topbar-renderer,
                body.sb-miniplayer #header-bar,
                body.sb-miniplayer .watch-below-the-player,
                body.sb-miniplayer ytm-single-column-watch-next-results-renderer,
                body.sb-miniplayer ytm-item-section-renderer,
                body.sb-miniplayer #related,
                body.sb-miniplayer #below,
                body.sb-miniplayer #secondary,
                body.sb-miniplayer .ytp-chrome-top,
                body.sb-miniplayer .ytp-chrome-bottom,
                body.sb-miniplayer .ytp-gradient-top,
                body.sb-miniplayer .ytp-gradient-bottom,
                body.sb-miniplayer .ytp-bezel,
                body.sb-miniplayer .ytm-player-overlay-renderer,
                body.sb-miniplayer .player-controls-content,
                body.sb-miniplayer ytm-custom-control,
                body.sb-miniplayer .ytp-spinner,
                body.sb-miniplayer .ytp-ce-element,
                body.sb-miniplayer .ytp-pause-overlay,
                body.sb-pip ytm-mobile-topbar-renderer,
                body.sb-pip #header-bar,
                body.sb-pip .watch-below-the-player,
                body.sb-pip ytm-single-column-watch-next-results-renderer,
                body.sb-pip ytm-item-section-renderer,
                body.sb-pip #related,
                body.sb-pip #below,
                body.sb-pip #secondary,
                body.sb-pip .ytp-chrome-top,
                body.sb-pip .ytp-chrome-bottom,
                body.sb-pip .ytp-gradient-top,
                body.sb-pip .ytp-gradient-bottom,
                body.sb-pip .ytp-bezel,
                body.sb-pip .ytm-player-overlay-renderer,
                body.sb-pip .ytm-player-controls-overlay,
                body.sb-pip .player-controls-content,
                body.sb-pip .player-controls-top,
                body.sb-pip .player-controls-middle,
                body.sb-pip .player-controls-bottom,
                body.sb-pip ytm-custom-control,
                body.sb-pip .ytp-spinner,
                body.sb-pip .ytp-ce-element,
                body.sb-pip .ytp-pause-overlay {
                    display: none !important;
                    opacity: 0 !important;
                }
                body.sb-miniplayer #player-container-id,
                body.sb-miniplayer .player-container,
                body.sb-miniplayer #player {
                    position: fixed !important;
                    top: 0 !important;
                    left: 0 !important;
                    right: auto !important;
                    bottom: auto !important;
                    width: 100vw !important;
                    height: 56.25vw !important;
                    max-height: 56.25vw !important;
                    min-height: 0 !important;
                    margin: 0 !important;
                    padding: 0 !important;
                    transform: none !important;
                    z-index: 2147483645 !important;
                    background: #000 !important;
                }
                body.sb-pip #player-container-id,
                body.sb-pip .player-container,
                body.sb-pip #player {
                    position: fixed !important;
                    top: 0 !important;
                    left: 0 !important;
                    right: 0 !important;
                    bottom: 0 !important;
                    width: 100vw !important;
                    height: 100vh !important;
                    max-height: 100vh !important;
                    min-height: 100vh !important;
                    margin: 0 !important;
                    padding: 0 !important;
                    transform: none !important;
                    z-index: 2147483645 !important;
                    background: #000 !important;
                }
                body.sb-miniplayer #movie_player,
                body.sb-miniplayer .html5-video-player,
                body.sb-miniplayer .html5-video-container,
                body.sb-pip #movie_player,
                body.sb-pip .html5-video-player,
                body.sb-pip .html5-video-container {
                    width: 100% !important;
                    height: 100% !important;
                    position: relative !important;
                    top: 0 !important;
                    left: 0 !important;
                    background: #000 !important;
                }
                body.sb-miniplayer video.html5-main-video,
                body.sb-miniplayer video,
                body.sb-pip video.html5-main-video,
                body.sb-pip video {
                    width: 100% !important;
                    height: 100% !important;
                    top: 0 !important;
                    left: 0 !important;
                    object-fit: contain !important;
                }
                html.sb-watch:not(.sb-user-muted) .ytp-unmute,
                html.sb-watch:not(.sb-user-muted) .ytm-unmute-button,
                html.sb-watch:not(.sb-user-muted) button[aria-label*="Tap to unmute"] {
                    opacity: 0 !important;
                    pointer-events: none !important;
                }
                html.sb-watch.sb-video-ready .ytp-spinner {
                    display: none !important;
                }
                html.sb-video-zoomed body:not(.sb-miniplayer):not(.sb-pip) #player-container-id:not(:fullscreen):not(:-webkit-full-screen) {
                    overflow: hidden !important;
                }
                html.sb-video-zoomed body:not(.sb-miniplayer):not(.sb-pip) .html5-video-container {
                    position: absolute !important;
                    inset: 0 !important;
                    width: 100% !important;
                    height: 100% !important;
                }
                html.sb-video-zoomed body:not(.sb-miniplayer):not(.sb-pip) video.html5-main-video,
                html.sb-video-zoomed body:not(.sb-miniplayer):not(.sb-pip) video {
                    position: absolute !important;
                    width: var(--sb-zoom-size, 100%) !important;
                    height: var(--sb-zoom-size, 100%) !important;
                    left: var(--sb-zoom-left, 0%) !important;
                    top: var(--sb-zoom-top, 0%) !important;
                    max-width: none !important;
                    max-height: none !important;
                    object-fit: contain !important;
                    transform: none !important;
                    z-index: 10 !important;
                }
                html.sb-video-zoomed #cinematics,
                html.sb-video-zoomed .ytp-cinematics-canvas,
                html.sb-video-zoomed .ytm-cinematics-container {
                    display: none !important;
                }
                .sb-zoom-badge {
                    position: absolute;
                    top: 14px;
                    left: 50%;
                    transform: translateX(-50%);
                    background: rgba(0, 0, 0, 0.72);
                    color: #fff;
                    font-family: Roboto, Arial, sans-serif;
                    font-size: 13px;
                    font-weight: 500;
                    padding: 6px 14px;
                    border-radius: 16px;
                    z-index: 2147483646;
                    pointer-events: none;
                    opacity: 0;
                    transition: opacity 0.2s ease;
                    white-space: nowrap;
                }
                .sb-zoom-badge.visible {
                    opacity: 1;
                }
            `;

            if (document.body) {
                var dimOverlay = document.getElementById('sb-dim-overlay');
                if (!dimOverlay) {
                    dimOverlay = document.createElement('div');
                    dimOverlay.id = 'sb-dim-overlay';
                    dimOverlay.className = 'sb-dim-overlay';
                    document.body.appendChild(dimOverlay);
                }
            }

            var subStyleId = 'sb-subtitle-style';
            var subStyle = document.getElementById(subStyleId);
            if (!subStyle) {
                subStyle = document.createElement('style');
                subStyle.id = subStyleId;
                document.head.appendChild(subStyle);
            }
            subStyle.textContent = `
                .caption-window, .ytp-caption-segment, .ytm-subtitle, .ytp-caption-container, .ytp-caption-segment span {
                    font-size: ${subtitleSize}% !important;
                    line-height: normal !important;
                }
                video::-webkit-media-text-track-display {
                    font-size: ${subtitleSize}% !important;
                }
            `;
            
            if ($isDark) {
                document.documentElement.setAttribute('dark', 'true');
            } else {
                document.documentElement.removeAttribute('dark');
            }
        })();
    """.trimIndent()

    /**
     * Script injected into the Browse WebView:
     * - Intercepts video (/watch) clicks & SPA history pushState/replaceState so videos open in the Watch WebView
     *   without losing browse scroll position.
     * - Keeps Shorts inside Browse, while letting Android pause any background miniplayer if a Short opens.
     * - Reports bottom pivot bar height so the miniplayer docks cleanly above YouTube's bottom navigation tabs.
     */
    fun browseObserverJs(): String = """
        (function() {
            if (window._sb_browse_observer_active) return;
            window._sb_browse_observer_active = true;

            function isWatchUrl(rawUrl) {
                if (!rawUrl) return false;
                try {
                    const u = new URL(rawUrl, window.location.origin);
                    const host = u.hostname.toLowerCase();
                    if (host === 'youtu.be') return u.pathname.length > 1;
                    if (!host.includes('youtube.com')) return false;
                    if (u.pathname.startsWith('/shorts')) return false;
                    const v = u.searchParams.get('v');
                    return !!(v && v.length > 0);
                } catch (e) {
                    return false;
                }
            }

            function resolveUrl(rawUrl) {
                try {
                    return new URL(rawUrl, window.location.origin).href;
                } catch (e) {
                    return rawUrl;
                }
            }

            window._sb_pauseBrowseVideos = function() {
                document.querySelectorAll('video').forEach(v => {
                    try {
                        v.muted = true;
                        if (!v.paused) v.pause();
                    } catch (e) {}
                });
            };

            window._sb_auto_switch_until = 0;
            window._sb_switch_dialog_until = 0;
            window._sb_account_picked_at = 0;
            window._sb_armSwitchAccount = function() {
                window._sb_auto_switch_until = Date.now() + 8000;
                window._sb_switch_dialog_until = Date.now() + 60000;
                try { AndroidBridge.notifyAccountSwitchStage(1); } catch (e) {}
                tryAutoSwitchAccount();
            };

            function rewriteSwitchContinueUrl(rawHref) {
                try {
                    const u = new URL(rawHref, window.location.origin);
                    const host = u.hostname.toLowerCase();
                    if (host.includes('accounts.google.com') || host.includes('accounts.youtube.com') || u.pathname.includes('signin')) {
                        let changed = false;
                        ['continue', 'next'].forEach(param => {
                            const val = u.searchParams.get(param);
                            if (val && (val.includes('/select_site') || val.includes('/account') || val.includes('/feed/you') || val.includes('/feed/library'))) {
                                u.searchParams.set(param, 'https://m.youtube.com/');
                                changed = true;
                            }
                        });
                        if (changed) return u.toString();
                    }
                } catch (e) {}
                return null;
            }

            function clickInteractiveElement(el) {
                if (!el) return;
                const inner = el.querySelector && el.querySelector('a[href], button, [role="button"], [role="link"]');
                const target = inner || el;
                try {
                    target.dispatchEvent(new PointerEvent('pointerdown', { bubbles: true, cancelable: true }));
                    target.dispatchEvent(new MouseEvent('mousedown', { bubbles: true, cancelable: true }));
                    target.dispatchEvent(new PointerEvent('pointerup', { bubbles: true, cancelable: true }));
                    target.dispatchEvent(new MouseEvent('mouseup', { bubbles: true, cancelable: true }));
                    target.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true }));
                    target.click();
                } catch (e) {
                    try { el.click(); } catch (e2) {}
                }
            }

            function isAnySwitcherDialogVisible() {
                const sels = ['ytm-dialog-renderer', 'bottom-sheet-container', 'tp-yt-paper-dialog[aria-hidden="false"]', '.ytm-bottom-sheet-layout', 'ytm-multi-page-menu-renderer'];
                for (const s of sels) {
                    const nodes = document.querySelectorAll(s);
                    for (const n of nodes) {
                        const st = window.getComputedStyle(n);
                        if (st.display === 'none' || st.visibility === 'hidden' || st.opacity === '0') continue;
                        const r = n.getBoundingClientRect();
                        if (r.width > 40 && r.height > 40) return true;
                    }
                }
                return false;
            }

            function tryAutoSwitchAccount() {
                if (Date.now() > window._sb_auto_switch_until) return;
                const path = window.location.pathname;
                if (!path.startsWith('/select_site') && !path.startsWith('/account')) {
                    window._sb_auto_switch_until = 0;
                    return;
                }

                // If switcher dialog already popped open, stop auto-clicking so user can pick their account
                if (isAnySwitcherDialogVisible()) {
                    window._sb_auto_switch_until = 0;
                    return;
                }

                const candidates = Array.from(document.querySelectorAll('a[href], button, [role="menuitem"], [role="button"], [role="link"], ytm-setting-item-renderer, ytm-compact-link-renderer, yt-list-item-view-model, tp-yt-paper-item, .setting-item'));
                for (const el of candidates) {
                    if (el.id === 'sb-you-switch-btn') continue;
                    const href = (el.getAttribute && el.getAttribute('href')) || '';
                    const text = (el.textContent || '').trim().toLowerCase();
                    if (text.length > 80 && !href) continue;
                    const label = ((el.getAttribute && el.getAttribute('aria-label')) || '').toLowerCase();
                    if (href.includes('AccountChooser') || href.includes('channel_switcher') || href.includes('switch_account') ||
                        text.includes('switch account') || text.includes('vaihda tili') ||
                        label.includes('switch account') || label.includes('vaihda tili')) {
                        window._sb_auto_switch_until = 0;
                        window._sb_switch_dialog_until = Date.now() + 60000;
                        try { AndroidBridge.notifyAccountSwitchStage(1); } catch (e) {}
                        const rewritten = href ? rewriteSwitchContinueUrl(href) : null;
                        if (rewritten) {
                            window.location.href = rewritten;
                        } else {
                            clickInteractiveElement(el);
                        }
                        return;
                    }
                }
            }

            function syncYouPageSwitchButton() {
                const path = window.location.pathname;
                const onYouPage = path.startsWith('/feed/you') || path.startsWith('/feed/library');
                const existing = document.getElementById('sb-you-switch-btn');
                if (!onYouPage) {
                    if (existing) existing.remove();
                    return;
                }
                // Check if YouTube already renders a native "Switch account" button on this page
                const hasNativeSwitch = Array.from(document.querySelectorAll('button, a[href], yt-chip-cloud-chip-renderer, ytm-chip-cloud-chip-renderer'))
                    .some(el => el.id !== 'sb-you-switch-btn' && ((el.textContent || '').trim().toLowerCase().includes('switch account') || (el.textContent || '').trim().toLowerCase().includes('vaihda tili')));
                if (hasNativeSwitch) {
                    if (existing) existing.remove();
                    return;
                }
                if (existing) return;

                const host = document.querySelector('ytm-channel-profile-header-renderer') ||
                             document.querySelector('.ytm-profile-header-renderer') ||
                             document.querySelector('ytm-browse .section-list') ||
                             document.querySelector('ytm-browse');
                if (!host || !host.parentNode) return;

                const isDarkMode = document.documentElement.getAttribute('dark') === 'true';
                const btn = document.createElement('button');
                btn.id = 'sb-you-switch-btn';
                btn.type = 'button';
                btn.textContent = 'Switch account';
                btn.style.cssText = [
                    'display:inline-flex',
                    'align-items:center',
                    'gap:6px',
                    'margin:8px 16px 4px 16px',
                    'padding:8px 16px',
                    'border-radius:18px',
                    'border:none',
                    'font-family:Roboto,Arial,sans-serif',
                    'font-size:13px',
                    'font-weight:500',
                    'cursor:pointer',
                    isDarkMode ? 'background:#272727;color:#f1f1f1;' : 'background:#f2f2f2;color:#0f0f0f;'
                ].join(';');
                btn.addEventListener('click', (e) => {
                    e.preventDefault();
                    e.stopPropagation();
                    try {
                        AndroidBridge.requestSwitchAccount();
                    } catch (err) {
                        window.location.href = 'https://m.youtube.com/select_site';
                    }
                });
                if (host.tagName && host.tagName.toLowerCase().includes('header')) {
                    host.parentNode.insertBefore(btn, host.nextSibling);
                } else {
                    host.insertBefore(btn, host.firstChild);
                }
            }

            // Keep inline feed previews muted so Browse never steals AudioFocus from the Watch miniplayer
            function enforceBrowseMutePolicy() {
                if (window.location.pathname.startsWith('/shorts')) return;
                document.querySelectorAll('video').forEach(v => {
                    if (!v.muted) {
                        v.muted = true;
                    }
                });
            }
            setInterval(enforceBrowseMutePolicy, 300);

            // Distinguish real taps from scroll/fling gestures so scrolling feeds never opens Watch
            let touchStartX = 0;
            let touchStartY = 0;
            let touchMoved = false;
            window._sb_last_browse_tap = 0;
            document.addEventListener('touchstart', (e) => {
                if (e.touches && e.touches.length === 1) {
                    touchStartX = e.touches[0].clientX;
                    touchStartY = e.touches[0].clientY;
                    touchMoved = false;
                } else {
                    touchMoved = true;
                }
            }, { passive: true, capture: true });
            document.addEventListener('touchmove', (e) => {
                if (!touchMoved && e.touches && e.touches.length === 1) {
                    if (Math.abs(e.touches[0].clientX - touchStartX) > 14 || Math.abs(e.touches[0].clientY - touchStartY) > 14) {
                        touchMoved = true;
                    }
                }
            }, { passive: true, capture: true });
            document.addEventListener('touchend', () => {
                if (!touchMoved) {
                    window._sb_last_browse_tap = Date.now();
                }
            }, { passive: true, capture: true });

            // Intercept share button, video links, and brand-account switch clicks
            document.addEventListener('click', (e) => {
                const shareButton = e.target.closest('button[aria-label*="Share"], button[aria-label*="Jaa"], .ytm-share-button, .share-panel-service-button, .yt-spec-button-shape-next[aria-label*="Share"], .yt-spec-button-shape-next[aria-label*="Jaa"]');
                if (shareButton) {
                    e.preventDefault();
                    e.stopPropagation();
                    AndroidBridge.share(window.location.href);
                    return;
                }

                // Cancel auto-switch if user taps the Settings header Back arrow
                const backBtn = e.target.closest('button[aria-label*="Back"], button[aria-label*="back"], button[aria-label*="Navigate up"], button[aria-label*="Takaisin"], .topbar-back-button, .mobile-topbar-header-back-button');
                if (backBtn) {
                    window._sb_auto_switch_until = 0;
                    window._sb_switch_dialog_until = 0;
                    try { AndroidBridge.notifyAccountSwitchStage(0); } catch (err) {}
                }

                // Track manual "Switch account" clicks & brand-account selection inside switcher dialog
                const switchTrigger = e.target.closest('a[href*="AccountChooser"], a[href*="channel_switcher"], ytm-setting-item-renderer, ytm-compact-link-renderer, yt-list-item-view-model, button, [role="menuitem"]');
                if (switchTrigger && switchTrigger.id !== 'sb-you-switch-btn') {
                    const stText = (switchTrigger.textContent || '').trim().toLowerCase();
                    const stLabel = (switchTrigger.getAttribute('aria-label') || '').toLowerCase();
                    const stHref = switchTrigger.getAttribute('href') || '';
                    if (stHref.includes('AccountChooser') || stHref.includes('channel_switcher') ||
                        ((stText.includes('switch account') || stText.includes('vaihda tili')) && stText.length < 80) ||
                        stLabel.includes('switch account') || stLabel.includes('vaihda tili')) {
                        window._sb_switch_dialog_until = Date.now() + 60000;
                        try { AndroidBridge.notifyAccountSwitchStage(1); } catch (err) {}
                    } else if (Date.now() < window._sb_switch_dialog_until) {
                        const inDialog = switchTrigger.closest('ytm-dialog-renderer, bottom-sheet-container, tp-yt-paper-dialog, .ytm-bottom-sheet-layout, ytm-multi-page-menu-renderer, ytm-account-section-list-renderer') ||
                                         switchTrigger.matches('ytm-account-item-renderer, ytm-channel-item-renderer') ||
                                         !!e.target.closest('ytm-account-item-renderer, ytm-channel-item-renderer');
                        const isClose = stLabel.includes('close') || stLabel.includes('cancel') || stLabel.includes('dismiss') || stText === 'cancel';
                        if (inDialog && !isClose) {
                            window._sb_account_picked_at = Date.now();
                            try { AndroidBridge.notifyAccountSwitchStage(2); } catch (err) {}
                        }
                    }
                }

                // Ignore clicks on overflow/action menus inside video cards
                if (e.target.closest('ytm-menu-renderer, .ytm-menu-renderer, button[aria-label*="Action menu"], button[aria-label*="More actions"]')) {
                    return;
                }

                const anchor = e.target.closest('a[href]');
                if (anchor) {
                    const href = anchor.getAttribute('href');
                    if (href && isWatchUrl(href)) {
                        if (!e.isTrusted || touchMoved) {
                            return;
                        }
                        window._sb_last_browse_tap = Date.now();
                        e.preventDefault();
                        e.stopPropagation();
                        e.stopImmediatePropagation();
                        window._sb_pauseBrowseVideos();
                        AndroidBridge.openVideo(resolveUrl(href));
                        return;
                    }
                    if (href) {
                        const rewritten = rewriteSwitchContinueUrl(resolveUrl(href));
                        if (rewritten) {
                            anchor.setAttribute('href', rewritten);
                        }
                    }
                }
            }, true);

            // Intercept SPA pushState navigations to /watch only when backed by a real recent tap (never during scroll)
            if (!window._sb_history_wrapped) {
                window._sb_history_wrapped = true;
                const origPush = history.pushState.bind(history);
                const origReplace = history.replaceState.bind(history);

                history.pushState = function(state, title, url) {
                    const hasRecentTap = (Date.now() - window._sb_last_browse_tap) < 1500 && !touchMoved;
                    if (url && isWatchUrl(url) && hasRecentTap) {
                        window._sb_pauseBrowseVideos();
                        AndroidBridge.openVideo(resolveUrl(url));
                        return;
                    }
                    const res = origPush(state, title, url);
                    AndroidBridge.onNavigationStateChanged();
                    return res;
                };

                history.replaceState = function(state, title, url) {
                    const res = origReplace(state, title, url);
                    AndroidBridge.onNavigationStateChanged();
                    return res;
                };
            }

            function removeIntentLinks() {
                document.querySelectorAll('a[href^="intent://"], [onclick*="intent://"]').forEach(el => {
                    el.style.display = 'none';
                    el.remove();
                });
            }
            setInterval(removeIntentLinks, 2000);
            removeIntentLinks();

            window.addEventListener('scroll', () => {
                AndroidBridge.onScroll(window.scrollY);
            }, { passive: true });

            let lastHref = null;
            let lastPivotHeight = -1;
            setInterval(() => {
                tryAutoSwitchAccount();
                syncYouPageSwitchButton();

                // Fallback for SPA-only brand-account switch when dialog closes without full reload
                if (window._sb_account_picked_at > 0 && (Date.now() - window._sb_account_picked_at) > 1300) {
                    if (!isAnySwitcherDialogVisible()) {
                        window._sb_account_picked_at = 0;
                        window._sb_switch_dialog_until = 0;
                        try { AndroidBridge.notifyAccountSwitchStage(3); } catch (err) {}
                    }
                }

                const href = window.location.href;
                if (href !== lastHref) {
                    lastHref = href;
                    AndroidBridge.onNavigationStateChanged();
                    // Safety net: only redirect /watch if backed by a recent tap
                    if (isWatchUrl(href) && (Date.now() - window._sb_last_browse_tap) < 2500) {
                        window._sb_pauseBrowseVideos();
                        AndroidBridge.openVideo(href);
                        if (history.length > 1) history.back();
                    }
                }

                // Measure bottom pivot bar if docked at bottom across viewport width
                let pivotHeight = 0;
                const pivot = document.querySelector('ytm-pivot-bar-renderer');
                if (pivot) {
                    const rect = pivot.getBoundingClientRect();
                    if (rect.height > 20 && rect.height < 120 && rect.width > window.innerWidth * 0.5 && rect.bottom >= window.innerHeight - 10) {
                        pivotHeight = rect.height;
                    }
                }
                if (Math.abs(pivotHeight - lastPivotHeight) > 1) {
                    lastPivotHeight = pivotHeight;
                    AndroidBridge.updatePivotBarHeight(pivotHeight);
                }
            }, 350);
        })();
    """.trimIndent()

    /**
     * Script injected into the Watch WebView:
     * - SponsorBlock, ad detection & skipping, metadata, playback state, captions, auto-dim
     * - Transition pause guard so fullscreen exit, PiP, window resize/minimize on tablets never pause playback
     * - Non-watch navigation redirection to Browse WebView (e.g. tapping Channel, Home, Search minimizes video)
     * - Reports player bounding rect for accurate swipe-down gesture hit-testing
     */
    fun watchObserverJs(): String = """
        (function() {
            if (window._sb_observer_active) return;
            window._sb_observer_active = true;

            window._sb_user_paused = false;
            window._sb_user_muted = false;
            window._sb_transition_until = 0;
            window._sb_last_pause_click = 0;
            window._sb_pip_active = false;
            window._sb_is_minimized = false;
            window._sb_video_load_ts = Date.now();

            if (!window._sb_pause_hooked) {
                window._sb_pause_hooked = true;
                const origPause = HTMLMediaElement.prototype.pause;
                HTMLMediaElement.prototype.pause = function() {
                    const recentUserPause = (Date.now() - window._sb_last_pause_click) < 800;
                    const inTransition = Date.now() < window._sb_transition_until || window._sb_pip_active;
                    if (!recentUserPause && !window._sb_user_paused && inTransition && !this.ended) {
                        if (window._sb_schedulePlayerSync) window._sb_schedulePlayerSync();
                        return;
                    }
                    return origPause.apply(this, arguments);
                };
            }

            // Clear stale muted preference from YouTube player storage so new Watch loads start unmuted
            try {
                const rawVol = localStorage.getItem('yt-player-volume');
                if (rawVol && rawVol.includes('"muted":true')) {
                    const parsed = JSON.parse(rawVol);
                    if (parsed && parsed.data) {
                        const inner = JSON.parse(parsed.data);
                        if (inner && inner.muted) {
                            inner.muted = false;
                            if (!inner.volume || inner.volume === 0) inner.volume = 100;
                            parsed.data = JSON.stringify(inner);
                            localStorage.setItem('yt-player-volume', JSON.stringify(parsed));
                        }
                    }
                }
            } catch (e) {}

            window._sb_ensureUnmuted = function() {
                document.documentElement.classList.add('sb-watch');
                document.documentElement.classList.toggle('sb-user-muted', !!window._sb_user_muted);
                if (window._sb_user_muted) return;
                const v = document.querySelector('video');
                if (v) {
                    if (v.muted) v.muted = false;
                    if (v.volume === 0) v.volume = 1.0;
                }
                const player = document.getElementById('movie_player');
                if (player) {
                    try {
                        if (typeof player.isMuted === 'function' && player.isMuted() && typeof player.unMute === 'function') {
                            player.unMute();
                        }
                        if (typeof player.getVolume === 'function' && player.getVolume() === 0 && typeof player.setVolume === 'function') {
                            player.setVolume(100);
                        }
                    } catch (e) {}
                }
                const unmuteOverlay = document.querySelector('.ytp-unmute, .ytm-unmute-button, button[aria-label*="Tap to unmute"], button[aria-label*="Unmute"], button[aria-label*="Poista mykistys"]');
                if (unmuteOverlay && unmuteOverlay.offsetParent !== null) {
                    try { unmuteOverlay.click(); } catch (e) {}
                }
            };

            if (!window._sb_unmute_observer && window.MutationObserver) {
                window._sb_unmute_observer = new MutationObserver(() => {
                    if (window._sb_user_muted) return;
                    const overlay = document.querySelector('.ytp-unmute, .ytm-unmute-button, button[aria-label*="Tap to unmute"]');
                    const v = document.querySelector('video');
                    if (overlay || (v && v.muted)) {
                        window._sb_ensureUnmuted();
                    }
                });
                window._sb_unmute_observer.observe(document.documentElement, { childList: true, subtree: true });
            }
            window._sb_ensureUnmuted();

            window._sb_guardTransition = function(durationMs) {
                const dur = durationMs || 1800;
                window._sb_transition_until = Math.max(window._sb_transition_until, Date.now() + dur);
            };

            let lastPlayerSyncAt = 0;
            window._sb_schedulePlayerSync = function() {
                const now = Date.now();
                if (now - lastPlayerSyncAt < 450) return;
                lastPlayerSyncAt = now;
                setTimeout(() => {
                    window._sb_resumeIfNeeded();
                }, 40);
            };

            window._sb_resumeIfNeeded = function() {
                const v = document.querySelector('video');
                if (!v || v.ended || window._sb_user_paused) return;
                if (v.paused) {
                    v.play().catch(() => {});
                }
                const player = document.getElementById('movie_player');
                if (player && typeof player.playVideo === 'function') {
                    try {
                        const state = typeof player.getPlayerState === 'function' ? player.getPlayerState() : -1;
                        if (v.paused || state === 2 || state === 5 || state === -1) {
                            player.playVideo();
                        }
                    } catch (e) {}
                }
            };

            window._sb_refreshCaptions = function() {
                const player = document.getElementById('movie_player');
                if (!player || typeof player.getOption !== 'function' || typeof player.setOption !== 'function') return;
                try {
                    const track = player.getOption('captions', 'track');
                    if (track && track.languageCode) {
                        player.setOption('captions', 'track', {});
                        setTimeout(() => {
                            try { player.setOption('captions', 'track', track); } catch (e) {}
                        }, 60);
                    }
                } catch (e) {}
            };

            window._sb_video_zoom = 1.0;
            let zoomBadgeTimer = null;

            function getFillScale() {
                const v = document.querySelector('video');
                const container = document.querySelector('#movie_player') || document.querySelector('#player-container-id');
                if (!v || !container || !v.videoWidth || !v.videoHeight) return 1.15;
                const r = container.getBoundingClientRect();
                if (!r.width || !r.height) return 1.15;
                const vRatio = v.videoWidth / v.videoHeight;
                const cRatio = r.width / r.height;
                const ratio = Math.max(cRatio / vRatio, vRatio / cRatio);
                return Math.min(2.5, Math.max(1.0, ratio));
            }

            function showZoomBadge(text) {
                const host = document.querySelector('#movie_player') || document.querySelector('#player-container-id');
                if (!host) return;
                let badge = host.querySelector('.sb-zoom-badge');
                if (!badge) {
                    badge = document.createElement('div');
                    badge.className = 'sb-zoom-badge';
                    host.appendChild(badge);
                }
                badge.textContent = text;
                badge.classList.add('visible');
                if (zoomBadgeTimer) clearTimeout(zoomBadgeTimer);
                zoomBadgeTimer = setTimeout(() => {
                    badge.classList.remove('visible');
                }, 1100);
            }

            function getZoomContainer() {
                const v = document.querySelector('video.html5-main-video') || document.querySelector('video');
                return (v && v.closest && v.closest('.html5-video-container')) ||
                       document.querySelector('#movie_player') ||
                       document.querySelector('#player-container-id');
            }

            function applyVideoZoom(scale, panXPct, panYPct, labelText) {
                const clamped = Math.min(3.0, Math.max(1.0, scale));
                window._sb_video_zoom = clamped;
                const isZoomed = clamped > 1.005;
                const maxPan = isZoomed ? (clamped - 1.0) * 50.0 : 0.0;
                const clampedPanX = isZoomed ? Math.min(maxPan, Math.max(-maxPan, panXPct || 0)) : 0.0;
                const clampedPanY = isZoomed ? Math.min(maxPan, Math.max(-maxPan, panYPct || 0)) : 0.0;
                window._sb_zoom_pan_x = clampedPanX;
                window._sb_zoom_pan_y = clampedPanY;
                document.documentElement.classList.toggle('sb-video-zoomed', isZoomed);
                if (isZoomed) {
                    const sizePct = (clamped * 100).toFixed(2) + '%';
                    const leftPct = (((1.0 - clamped) * 50.0) + clampedPanX).toFixed(2) + '%';
                    const topPct = (((1.0 - clamped) * 50.0) + clampedPanY).toFixed(2) + '%';
                    document.documentElement.style.setProperty('--sb-zoom-size', sizePct);
                    document.documentElement.style.setProperty('--sb-zoom-left', leftPct);
                    document.documentElement.style.setProperty('--sb-zoom-top', topPct);
                } else {
                    document.documentElement.style.removeProperty('--sb-zoom-size');
                    document.documentElement.style.removeProperty('--sb-zoom-left');
                    document.documentElement.style.removeProperty('--sb-zoom-top');
                }
                if (labelText) {
                    showZoomBadge(labelText);
                }
            }

            window._sb_resetVideoZoom = function() {
                applyVideoZoom(1.0, 0, 0, null);
            };

            let pinchActive = false;
            let pinchStartDist = 0;
            let pinchStartScale = 1.0;
            let pinchPrevMidX = 0;
            let pinchPrevMidY = 0;
            let pinchScaleChanged = false;
            let pinchSuppressUntil = 0;
            let prePinchPlaybackRate = 1.0;
            let lastSingleTouchTarget = null;
            let lastSinglePointerId = null;
            let synthesizingCancel = false;
            let synthesizingRateRestore = false;

            function touchDist(t0, t1) {
                return Math.hypot(t1.clientX - t0.clientX, t1.clientY - t0.clientY);
            }

            function isTargetInPlayer(target) {
                if (document.fullscreenElement || document.webkitFullscreenElement) return true;
                return !!(target && target.closest && target.closest('#player-container-id, .player-container, #movie_player, .html5-video-player, video'));
            }

            function restorePrePinchPlaybackRate() {
                if (synthesizingRateRestore) return;
                const v = document.querySelector('video.html5-main-video') || document.querySelector('video');
                if (!v || Math.abs(v.playbackRate - prePinchPlaybackRate) < 0.01) return;
                synthesizingRateRestore = true;
                try {
                    v.playbackRate = prePinchPlaybackRate;
                    const mp = document.querySelector('#movie_player');
                    if (mp && typeof mp.setPlaybackRate === 'function') {
                        mp.setPlaybackRate(prePinchPlaybackRate);
                    }
                } catch (_) {}
                setTimeout(() => { synthesizingRateRestore = false; }, 0);
            }

            function cancelYouTubeHoldGesture() {
                if (!lastSingleTouchTarget || synthesizingCancel) return;
                synthesizingCancel = true;
                try {
                    if (lastSinglePointerId !== null && typeof PointerEvent === 'function') {
                        lastSingleTouchTarget.dispatchEvent(new PointerEvent('pointercancel', {
                            bubbles: true,
                            cancelable: false,
                            pointerId: lastSinglePointerId,
                            pointerType: 'touch'
                        }));
                    }
                    lastSingleTouchTarget.dispatchEvent(new Event('touchcancel', {
                        bubbles: true,
                        cancelable: false
                    }));
                } catch (_) {}
                synthesizingCancel = false;
            }

            function initPinchFrame(t0, t1) {
                pinchActive = true;
                pinchScaleChanged = false;
                pinchSuppressUntil = Date.now() + 900;
                pinchStartDist = Math.max(10, touchDist(t0, t1));
                pinchStartScale = window._sb_video_zoom || 1.0;
                pinchPrevMidX = (t0.clientX + t1.clientX) * 0.5;
                pinchPrevMidY = (t0.clientY + t1.clientY) * 0.5;
            }

            document.addEventListener('pointerdown', (e) => {
                if (!e.isTrusted || synthesizingCancel) return;
                if (window._sb_is_minimized || window._sb_pip_active) return;
                if (!isTargetInPlayer(e.target)) return;
                if (e.isPrimary) {
                    lastSinglePointerId = e.pointerId;
                    lastSingleTouchTarget = e.target;
                }
                if (!e.isPrimary || pinchActive || Date.now() < pinchSuppressUntil) {
                    e.preventDefault();
                    e.stopImmediatePropagation();
                }
            }, { passive: false, capture: true });

            ['pointermove', 'pointerup', 'click', 'contextmenu'].forEach((evtName) => {
                document.addEventListener(evtName, (e) => {
                    if (!e.isTrusted || synthesizingCancel) return;
                    if (!pinchActive && Date.now() >= pinchSuppressUntil) return;
                    if (!isTargetInPlayer(e.target)) return;
                    e.preventDefault();
                    e.stopImmediatePropagation();
                }, { passive: false, capture: true });
            });

            document.addEventListener('ratechange', (e) => {
                if (!pinchActive && Date.now() >= pinchSuppressUntil) return;
                if (e.target && e.target.tagName === 'VIDEO') {
                    restorePrePinchPlaybackRate();
                }
            }, true);

            document.addEventListener('touchstart', (e) => {
                if (!e.isTrusted || synthesizingCancel) return;
                if (window._sb_is_minimized || window._sb_pip_active) return;
                if (!e.touches) return;
                if (e.touches.length === 1 && Date.now() >= pinchSuppressUntil) {
                    if (isTargetInPlayer(e.target)) {
                        lastSingleTouchTarget = e.target;
                        const v = document.querySelector('video.html5-main-video') || document.querySelector('video');
                        prePinchPlaybackRate = (v && v.playbackRate) ? v.playbackRate : 1.0;
                    }
                    return;
                }
                if (e.touches.length >= 2) {
                    if (isTargetInPlayer(e.target)) {
                        e.preventDefault();
                        e.stopImmediatePropagation();
                        cancelYouTubeHoldGesture();
                        restorePrePinchPlaybackRate();
                        initPinchFrame(e.touches[0], e.touches[1]);
                    }
                }
            }, { passive: false, capture: true });

            document.addEventListener('touchmove', (e) => {
                if (!e.isTrusted) return;
                if (!pinchActive) {
                    if (Date.now() < pinchSuppressUntil && isTargetInPlayer(e.target)) {
                        e.preventDefault();
                        e.stopImmediatePropagation();
                    }
                    return;
                }
                if (!e.touches || e.touches.length < 2) {
                    e.preventDefault();
                    e.stopImmediatePropagation();
                    return;
                }
                e.preventDefault();
                e.stopImmediatePropagation();
                pinchSuppressUntil = Date.now() + 900;
                restorePrePinchPlaybackRate();

                const prevScale = window._sb_video_zoom || 1.0;
                const prevPanX = window._sb_zoom_pan_x || 0;
                const prevPanY = window._sb_zoom_pan_y || 0;

                const dist = touchDist(e.touches[0], e.touches[1]);
                const rawScale = pinchStartScale * (dist / pinchStartDist);
                const clamped = Math.min(3.0, Math.max(1.0, rawScale));
                if (Math.abs(clamped - pinchStartScale) > 0.03) {
                    pinchScaleChanged = true;
                }

                const midX = (e.touches[0].clientX + e.touches[1].clientX) * 0.5;
                const midY = (e.touches[0].clientY + e.touches[1].clientY) * 0.5;
                const container = getZoomContainer();
                const rect = container ? container.getBoundingClientRect() : null;
                let panX = prevPanX;
                let panY = prevPanY;
                if (rect && rect.width > 10 && rect.height > 10) {
                    const relXPct = ((pinchPrevMidX - (rect.left + rect.width * 0.5)) / rect.width) * 100;
                    const relYPct = ((pinchPrevMidY - (rect.top + rect.height * 0.5)) / rect.height) * 100;
                    const ratio = clamped / Math.max(1.0, prevScale);
                    const dMidXPct = ((midX - pinchPrevMidX) / rect.width) * 100;
                    const dMidYPct = ((midY - pinchPrevMidY) / rect.height) * 100;
                    panX = (prevPanX - relXPct) * ratio + relXPct + dMidXPct;
                    panY = (prevPanY - relYPct) * ratio + relYPct + dMidYPct;
                }
                pinchPrevMidX = midX;
                pinchPrevMidY = midY;

                const fillScale = getFillScale();
                let label = clamped.toFixed(1) + '\u00D7';
                if (clamped <= 1.05) {
                    label = 'Original';
                } else if (fillScale > 1.08 && Math.abs(clamped - fillScale) < 0.06) {
                    label = 'Zoomed to fill';
                }
                applyVideoZoom(clamped, panX, panY, pinchScaleChanged ? label : null);
            }, { passive: false, capture: true });

            function finishPinch(e) {
                if (!e.isTrusted || synthesizingCancel) return;
                if (!pinchActive) return;
                pinchSuppressUntil = Date.now() + 600;
                restorePrePinchPlaybackRate();
                if (e.touches && e.touches.length === 2) {
                    initPinchFrame(e.touches[0], e.touches[1]);
                    e.preventDefault();
                    e.stopImmediatePropagation();
                    return;
                }
                if (!e.touches || e.touches.length < 2) {
                    pinchActive = false;
                    e.preventDefault();
                    e.stopImmediatePropagation();
                    const current = window._sb_video_zoom || 1.0;
                    const fillScale = getFillScale();
                    if (current < 1.08) {
                        applyVideoZoom(1.0, 0, 0, 'Original');
                    } else if (pinchScaleChanged && fillScale > 1.08 && Math.abs(current - fillScale) < 0.08) {
                        applyVideoZoom(fillScale, window._sb_zoom_pan_x || 0, window._sb_zoom_pan_y || 0, 'Zoomed to fill');
                    }
                    setTimeout(restorePrePinchPlaybackRate, 80);
                }
            }
            document.addEventListener('touchend', finishPinch, { passive: false, capture: true });
            document.addEventListener('touchcancel', finishPinch, { passive: false, capture: true });

            window._sb_setPipMode = function(enabled) {
                window._sb_pip_active = !!enabled;
                if (enabled) window._sb_resetVideoZoom();
                window._sb_guardTransition(2400);
                if (enabled) {
                    window.scrollTo(0, 0);
                    document.documentElement.classList.add('sb-pip');
                    document.body.classList.add('sb-pip');
                    document.body.classList.remove('sb-auto-dim');
                } else {
                    document.documentElement.classList.remove('sb-pip');
                    document.body.classList.remove('sb-pip');
                    if (!window._sb_is_minimized) {
                        setTimeout(() => window.dispatchEvent(new Event('resize')), 80);
                        setTimeout(() => {
                            window.dispatchEvent(new Event('resize'));
                            window._sb_refreshCaptions();
                            window._sb_resumeIfNeeded();
                        }, 360);
                        setTimeout(() => {
                            window._sb_refreshCaptions();
                            window._sb_resumeIfNeeded();
                        }, 800);
                    }
                }
                setTimeout(() => window._sb_resumeIfNeeded(), 80);
                setTimeout(() => window._sb_resumeIfNeeded(), 300);
            };

            window._sb_setMiniplayerMode = function(enabled) {
                if (window._sb_is_minimized === enabled) return;
                window._sb_is_minimized = enabled;
                window._sb_guardTransition(1800);
                const v = document.querySelector('video');
                const wasPlaying = v ? (!v.paused && !v.ended) : !window._sb_user_paused;
                if (enabled) {
                    window._sb_resetVideoZoom();
                    window._sb_saved_scroll_y = window.scrollY || 0;
                    window.scrollTo(0, 0);
                    document.documentElement.classList.add('sb-miniplayer');
                    document.body.classList.add('sb-miniplayer');
                    document.body.classList.remove('sb-auto-dim');
                } else {
                    document.documentElement.classList.remove('sb-miniplayer');
                    document.body.classList.remove('sb-miniplayer');
                    if (typeof window._sb_saved_scroll_y === 'number') {
                        window.scrollTo(0, window._sb_saved_scroll_y);
                    }
                    setTimeout(() => {
                        window.dispatchEvent(new Event('resize'));
                    }, 50);
                }
                if (wasPlaying && !window._sb_user_paused) {
                    setTimeout(() => window._sb_resumeIfNeeded(), 80);
                    setTimeout(() => window._sb_resumeIfNeeded(), 300);
                }
            };

            // Track intentional user pause and user mute vs system/autoplay transitions
            document.addEventListener('click', (e) => {
                const fsBtn = e.target.closest('.ytp-fullscreen-button, .ytm-fullscreen-button, .fullscreen-icon, button[aria-label*="ullscreen"], button[aria-label*="näyttö"], button[aria-label*="Exit full screen"]');
                if (fsBtn) {
                    window._sb_guardTransition(2200);
                    return;
                }
                const unmuteBtn = e.target.closest('.ytp-unmute, .ytm-unmute-button');
                if (unmuteBtn) {
                    window._sb_user_muted = false;
                    return;
                }
                const muteBtn = e.target.closest('.ytp-mute-button, .ytm-mute-button, button[aria-label*="Mute"], button[aria-label*="mute"], button[aria-label*="Mykist"]');
                if (muteBtn) {
                    const label = (muteBtn.getAttribute('aria-label') || '').toLowerCase();
                    if (label.includes('unmute') || label.includes('poista mykistys')) {
                        window._sb_user_muted = false;
                    } else {
                        const v = document.querySelector('video');
                        window._sb_user_muted = v ? !v.muted : true;
                    }
                    return;
                }
                const pauseBtn = e.target.closest('.ytp-play-button, .ytm-play-button, .icon-play-pause, .player-control-play-pause-icon, .player-controls-middle button, button[aria-label*="Pause"], button[aria-label*="pause"], button[aria-label*="Play"], button[aria-label*="play"]');
                if (pauseBtn) {
                    window._sb_last_pause_click = Date.now();
                    return;
                }
            }, true);

            document.addEventListener('keydown', (e) => {
                if (e.key === 'k' || e.key === 'K' || e.key === ' ' || e.key === 'MediaPlayPause' || e.key === 'MediaPause') {
                    window._sb_last_pause_click = Date.now();
                } else if (e.key === 'm' || e.key === 'M') {
                    const v = document.querySelector('video');
                    window._sb_user_muted = v ? !v.muted : !window._sb_user_muted;
                }
            }, true);

            ['fullscreenchange', 'webkitfullscreenchange', 'resize', 'orientationchange'].forEach(evt => {
                window.addEventListener(evt, () => {
                    window._sb_guardTransition(2000);
                    setTimeout(() => window._sb_resumeIfNeeded(), 150);
                    setTimeout(() => window._sb_resumeIfNeeded(), 450);
                }, true);
                document.addEventListener(evt, () => {
                    window._sb_guardTransition(2000);
                    setTimeout(() => window._sb_resumeIfNeeded(), 150);
                }, true);
            });

            function isWatchUrl(rawUrl) {
                if (!rawUrl) return false;
                try {
                    const u = new URL(rawUrl, window.location.origin);
                    const host = u.hostname.toLowerCase();
                    if (host === 'youtu.be') return u.pathname.length > 1;
                    if (!host.includes('youtube.com')) return false;
                    if (u.pathname.startsWith('/shorts')) return false;
                    const v = u.searchParams.get('v');
                    return !!(v && v.length > 0);
                } catch (e) {
                    return false;
                }
            }

            function isYouTubeBrowseUrl(rawUrl) {
                if (!rawUrl) return false;
                try {
                    const u = new URL(rawUrl, window.location.origin);
                    if (!u.hostname.toLowerCase().includes('youtube.com')) return false;
                    if (isWatchUrl(rawUrl)) return false;
                    const p = u.pathname;
                    return p === '/' || p.startsWith('/results') || p.startsWith('/@') || p.startsWith('/channel/') ||
                           p.startsWith('/c/') || p.startsWith('/user/') || p.startsWith('/feed/') ||
                           p.startsWith('/playlist') || p.startsWith('/shorts') || p.startsWith('/gaming') ||
                           p.startsWith('/podcasts');
                } catch (e) {
                    return false;
                }
            }

            function resolveUrl(rawUrl) {
                try {
                    return new URL(rawUrl, window.location.origin).href;
                } catch (e) {
                    return rawUrl;
                }
            }

            function closestInPath(e, selector) {
                if (e.target && e.target.closest) {
                    const direct = e.target.closest(selector);
                    if (direct) return direct;
                }
                if (typeof e.composedPath === 'function') {
                    const path = e.composedPath();
                    for (let i = 0; i < path.length; i++) {
                        const node = path[i];
                        if (node && node.nodeType === 1 && node.matches && node.matches(selector)) {
                            return node;
                        }
                    }
                }
                return null;
            }

            function triggerOpenBrowse(url) {
                if (window._sb_is_minimized || window._sb_pip_active) return;
                const resolved = resolveUrl(url);
                if (typeof window._sb_openBrowseOnce === 'function') {
                    window._sb_openBrowseOnce(resolved);
                    return;
                }
                const now = Date.now();
                if (window._sb_last_open_browse_ts && (now - window._sb_last_open_browse_ts) < 400 &&
                    window._sb_last_open_browse_url === resolved) {
                    return;
                }
                window._sb_last_open_browse_ts = now;
                window._sb_last_open_browse_url = resolved;
                AndroidBridge.openBrowse(resolved);
            }

            const homeLogoSelector = 'ytm-home-logo, #home-icon, a#logo, .mobile-topbar-header-endpoint, ' +
                'ytm-mobile-topbar-renderer a[href="/"], ' +
                'ytm-mobile-topbar-renderer button[aria-label*="YouTube"], ' +
                '#header-bar a[href="/"], ' +
                '#header-bar button[aria-label*="YouTube"]';

            function findBrowseTapDestination(e) {
                if (window._sb_is_minimized || window._sb_pip_active) return null;
                if (closestInPath(e, homeLogoSelector)) {
                    return 'https://m.youtube.com/';
                }
                if (closestInPath(e, 'ytm-menu-renderer, .ytm-menu-renderer, ytm-searchbox, button[aria-label*="Search"], button[aria-label*="Haku"]')) {
                    return null;
                }
                const anchor = closestInPath(e, 'a[href]');
                if (anchor) {
                    const href = anchor.getAttribute('href');
                    if (href && isYouTubeBrowseUrl(href)) {
                        return href;
                    }
                }
                return null;
            }

            function interceptClicks() {
                document.addEventListener('click', (e) => {
                    const shareButton = closestInPath(e, 'button[aria-label*="Share"], button[aria-label*="Jaa"], .ytm-share-button, .share-panel-service-button, .yt-spec-button-shape-next[aria-label*="Share"], .yt-spec-button-shape-next[aria-label*="Jaa"]');
                    if (shareButton) {
                        e.preventDefault();
                        e.stopPropagation();
                        AndroidBridge.share(window.location.href);
                        return;
                    }

                    if (!window._sb_watch_nav_guarded) {
                        const dest = findBrowseTapDestination(e);
                        if (dest) {
                            e.preventDefault();
                            e.stopPropagation();
                            e.stopImmediatePropagation();
                            triggerOpenBrowse(dest);
                        }
                    }
                }, true);

                if (!window._sb_watch_nav_guarded) {
                    window.addEventListener('yt-navigate-start', (e) => {
                        const url = e && e.detail && e.detail.url;
                        if (url && isYouTubeBrowseUrl(url)) {
                            e.preventDefault();
                            e.stopPropagation();
                            e.stopImmediatePropagation();
                            triggerOpenBrowse(url);
                        }
                    }, true);
                }
            }
            interceptClicks();

            if (!window._sb_watch_history_wrapped) {
                window._sb_watch_history_wrapped = true;
                if (!window._sb_watch_nav_guarded) {
                    const origPush = history.pushState.bind(history);
                    history.pushState = function(state, title, url) {
                        if (url && isYouTubeBrowseUrl(url)) {
                            triggerOpenBrowse(url);
                            return;
                        }
                        const res = origPush(state, title, url);
                        AndroidBridge.onNavigationStateChanged();
                        return res;
                    };
                    const origReplace = history.replaceState.bind(history);
                    history.replaceState = function(state, title, url) {
                        if (url && isYouTubeBrowseUrl(url)) {
                            triggerOpenBrowse(url);
                            return;
                        }
                        return origReplace(state, title, url);
                    };
                }
            }

            function removeIntentLinks() {
                document.querySelectorAll('a[href^="intent://"], [onclick*="intent://"]').forEach(el => {
                    el.style.display = 'none';
                    el.remove();
                });
            }
            setInterval(removeIntentLinks, 2000);
            removeIntentLinks();

            window.addEventListener('scroll', () => {
                AndroidBridge.onScroll(window.scrollY);
            }, { passive: true });

            let dimTimeout = null;
            function resetDimTimer() {
                if (dimTimeout) clearTimeout(dimTimeout);
                
                if (document.body && document.body.classList.contains('sb-auto-dim')) {
                    document.body.classList.remove('sb-auto-dim');
                }
                
                if (window._sb_auto_dim_enabled && !window._sb_is_minimized) {
                    dimTimeout = setTimeout(() => {
                        if (window._sb_is_minimized) return;
                        const video = document.querySelector('video');
                        const isAd = !!(
                            document.querySelector('.ad-showing') || 
                            document.querySelector('.ad-interrupting') ||
                            document.querySelector('.ytp-ad-player-overlay') ||
                            document.querySelector('.ytm-ad-playability-overlay-renderer') ||
                            document.querySelector('.ytp-ad-player-overlay-instream-info') ||
                            document.querySelector('.ytp-ad-player-overlay-layout') ||
                            document.querySelector('ytm-promoted-video-renderer') ||
                            document.querySelector('.ytp-ad-image') ||
                            document.querySelector('.ytm-promoted-sparkles-web-renderer') ||
                            document.querySelector('.ytp-ad-skip-button-slot')
                        );
                        const isWatchPage = window.location.pathname.startsWith('/watch') || window.location.pathname.startsWith('/shorts');
                        
                        const activeEl = document.activeElement;
                        const isTyping = activeEl && (activeEl.tagName === 'INPUT' || activeEl.tagName === 'TEXTAREA' || activeEl.isContentEditable);

                        if (isWatchPage && video && !video.paused && !isAd && !document.webkitIsFullScreen && !document.fullscreenElement && !isTyping) {
                            document.body.classList.add('sb-auto-dim');
                        } else if (isTyping) {
                            resetDimTimer();
                        }
                    }, 15000);
                }
            }
            
            ['mousedown', 'mousemove', 'keydown', 'scroll', 'touchstart', 'touchmove', 'wheel', 'input', 'focusin'].forEach(event => {
                document.addEventListener(event, resetDimTimer, { passive: true, capture: true });
            });
            window.addEventListener('popstate', resetDimTimer);
            window.addEventListener('hashchange', resetDimTimer);
            document.addEventListener('fullscreenchange', resetDimTimer);
            document.addEventListener('webkitfullscreenchange', resetDimTimer);

            window.resetDimTimer = resetDimTimer;
            resetDimTimer();

            function clearElement(el) {
                while (el.firstChild) {
                    el.removeChild(el.firstChild);
                }
            }

            function injectSponsorBlockStyles() {
                const styleId = 'sb-colors-style';
                if (document.getElementById(styleId)) return;
                const style = document.createElement('style');
                style.id = styleId;
                style.textContent = `
                    :root {
                        --sb-category-sponsor: #00d400;
                        --sb-category-selfpromo: #ffff00;
                        --sb-category-interaction: #cc00ff;
                        --sb-category-intro: #00ffff;
                        --sb-category-outro: #0202ed;
                        --sb-category-preview: #008fd6;
                        --sb-category-music_offtopic: #ff9900;
                        --sb-category-poi_highlight: #ff16b0;
                    }
                    .sb-segment {
                        position: absolute;
                        height: 100%;
                        opacity: 0.9;
                        pointer-events: none;
                        top: 0;
                    }
                `;
                document.head.appendChild(style);
            }

            window.setSegments = function(segments) {
                window._sb_segments = segments;
                renderSegments();
            };

            function renderSegments() {
                try {
                    const segments = window._sb_segments;
                    const video = document.querySelector('video');
                    if (!video || !video.duration || isNaN(video.duration)) return;

                    const progressBar = document.querySelector('yt-chaptered-progress-bar-line') ||
                                        document.querySelector('yt-progress-bar-line') ||
                                        document.querySelector('.ytProgressBarLineHost') ||
                                        document.querySelector('.ytm-progress-bar-line') ||
                                        document.querySelector('ytm-progress-bar');
                    
                    if (!progressBar) return;

                    let previewBar = progressBar.querySelector('#previewbar');
                    if (!previewBar) {
                        previewBar = document.createElement('ul');
                        previewBar.id = 'previewbar';
                        previewBar.style.cssText = 'position:absolute;top:0;left:0;width:100%;height:100%;pointer-events:none;z-index:2147483647;list-style:none;padding:0;margin:0;';
                        progressBar.appendChild(previewBar);
                    }

                    const renderKey = (segments ? segments.length : 0) + '_' + (video.duration ? Math.floor(video.duration) : 0);
                    if (previewBar.dataset.renderKey === renderKey) return;
                    previewBar.dataset.renderKey = renderKey;

                    clearElement(previewBar);
                    if (!segments || segments.length === 0) return;

                    segments.forEach(function(seg) {
                        var start = (seg.start / video.duration) * 100;
                        var end = (seg.end / video.duration) * 100;
                        if (seg.category === 'poi_highlight' && (end - start) < 1.5) {
                            end = start + 1.5;
                        }
                        var right = 100 - end;
                        if (start > 100) return;

                        var li = document.createElement('li');
                        li.className = 'previewbar sb-segment';
                        li.setAttribute('sponsorblock-category', seg.category);
                        li.style.position = 'absolute';
                        li.style.height = '100%';
                        li.style.left = start + '%';
                        li.style.right = right + '%';
                        li.style.backgroundColor = 'var(--sb-category-' + seg.category + ', #888)';
                        li.textContent = '\u00A0'; 
                        previewBar.appendChild(li);
                    });
                } catch (e) {
                    console.error('SponsorBlock render error:', e);
                }
            }

            function attachVideoListeners(video) {
                if (!video || video._sb_listener_added) return;
                video._sb_listener_added = true;
                const reportDimensions = () => {
                    if (video.videoWidth > 0 && video.videoHeight > 0) {
                        AndroidBridge.onVideoDimensionsChanged(video.videoWidth, video.videoHeight);
                    }
                };
                video.addEventListener('loadedmetadata', () => {
                    reportDimensions();
                    window._sb_ensureUnmuted();
                });
                video.addEventListener('resize', reportDimensions);
                video.addEventListener('volumechange', () => {
                    if (video.muted && !window._sb_user_muted) {
                        window._sb_ensureUnmuted();
                    }
                });
                video.addEventListener('play', () => {
                    window._sb_user_paused = false;
                    window._sb_ensureUnmuted();
                });
                video.addEventListener('playing', () => {
                    window._sb_user_paused = false;
                    window._sb_ensureUnmuted();
                    if (video.readyState >= 3) document.documentElement.classList.add('sb-video-ready');
                });
                video.addEventListener('waiting', () => {
                    document.documentElement.classList.remove('sb-video-ready');
                });
                video.addEventListener('pause', () => {
                    if (video.ended) return;
                    const recentUserPause = (Date.now() - window._sb_last_pause_click) < 800;
                    const inTransition = Date.now() < window._sb_transition_until || window._sb_pip_active;
                    if (!recentUserPause && inTransition && !window._sb_user_paused) {
                        setTimeout(() => {
                            if (video.paused && !video.ended && !window._sb_user_paused) {
                                video.play().catch(() => {});
                            }
                        }, 60);
                        setTimeout(() => {
                            if (video.paused && !video.ended && !window._sb_user_paused) {
                                video.play().catch(() => {});
                            }
                        }, 280);
                    } else {
                        window._sb_user_paused = true;
                    }
                });
                reportDimensions();
            }

            function getInfo() {
                const video = document.querySelector('video');
                const urlParams = new URLSearchParams(window.location.search);
                const videoId = urlParams.get('v');
                
                if (video) {
                    attachVideoListeners(video);
                }

                const isAd = !!(
                    document.querySelector('.ad-showing') || 
                    document.querySelector('.ad-interrupting') ||
                    document.querySelector('.ytp-ad-player-overlay') ||
                    document.querySelector('.ytm-ad-playability-overlay-renderer') ||
                    document.querySelector('.ytp-ad-player-overlay-instream-info') ||
                    document.querySelector('.ytp-ad-player-overlay-layout') ||
                    document.querySelector('ytm-promoted-video-renderer') ||
                    document.querySelector('.ytp-ad-image') ||
                    document.querySelector('.ytm-promoted-sparkles-web-renderer') ||
                    document.querySelector('.ytp-ad-skip-button-slot')
                );
                
                let title = document.title || '';
                if (title.endsWith(' - YouTube')) title = title.substring(0, title.length - 10);
                
                const channelEl = document.querySelector('.ytm-item-section-renderer-header .yt-core-attributed-string')
                               || document.querySelector('.ytm-channel-name')
                               || document.querySelector('.slim-owner-channel-name');
                const channelName = channelEl ? (channelEl.textContent || 'YouTube').trim() : 'YouTube';

                return { video, videoId, isAd, title, channelName };
            }
            
            let lastVideoId = null;
            window._sb_last_caption_video_id = null;
            let lastTitle = null;
            let lastChannel = null;
            let lastIsPlaying = null;
            let lastHref = null;
            let lastAdTime = 0;
            let lastRectSig = '';
            let brokenWatchTicks = 0;
            
            setInterval(() => {
                try {
                    const currentHref = window.location.href;
                    if (currentHref !== lastHref) {
                        lastHref = currentHref;
                        AndroidBridge.onNavigationStateChanged();
                    }

                    const { video, videoId, isAd, title, channelName } = getInfo();
                    window._sb_player = video;

                    // Self-heal if Polymer unmounted <ytm-watch> and mounted <ytm-browse> instead on /watch
                    if (window.location.pathname.startsWith('/watch') && videoId && document.readyState === 'complete' && !window._sb_pip_active) {
                        const hasBrowseMounted = !!(document.querySelector('ytm-browse') && !document.querySelector('ytm-watch'));
                        if (hasBrowseMounted) {
                            brokenWatchTicks++;
                            if (brokenWatchTicks >= 6) {
                                brokenWatchTicks = 0;
                                try {
                                    const u = new URL(window.location.href);
                                    const lastSec = Math.floor(window._sb_last_known_time || 0);
                                    if (lastSec > 1) u.searchParams.set('t', lastSec + 's');
                                    window.location.replace(u.href);
                                } catch (_) {
                                    window.location.replace(window.location.href);
                                }
                                return;
                            }
                        } else {
                            brokenWatchTicks = 0;
                        }
                    } else {
                        brokenWatchTicks = 0;
                    }

                    if (video && !video.paused && video.currentTime > 0) {
                        window._sb_last_known_time = video.currentTime;
                    }
                    
                    if (video && isAd) {
                        const skipBtn = document.querySelector('.ytp-ad-skip-button-modern, .ytp-ad-skip-button, .ytm-skip-ad-button, .videoAdUiSkipButton');
                        if (skipBtn) {
                            try { skipBtn.click(); } catch(e) {}
                        }
                    }
                    
                    if (videoId && videoId !== lastVideoId) {
                        lastVideoId = videoId;
                        window._sb_video_load_ts = Date.now();
                        window._sb_user_paused = false;
                        window._sb_user_muted = false;
                        window._sb_resetVideoZoom();
                        AndroidBridge.onVideoIdChanged(videoId);
                    }

                    if (video && !window._sb_user_muted) {
                        window._sb_ensureUnmuted();
                    }
                    document.documentElement.classList.toggle('sb-video-ready', !!(video && !video.paused && video.readyState >= 3));
                    if (video && !video.ended && !window._sb_user_paused) {
                        if (video.paused && (Date.now() - window._sb_video_load_ts < 3000)) {
                            window._sb_resumeIfNeeded();
                        } else if (!video.paused && (window._sb_pip_active || Date.now() < window._sb_transition_until)) {
                            const mp = document.getElementById('movie_player');
                            if (mp && typeof mp.getPlayerState === 'function' && mp.getPlayerState() === 2) {
                                window._sb_schedulePlayerSync();
                            }
                        }
                    }

                    if (title !== lastTitle || channelName !== lastChannel) {
                        lastTitle = title;
                        lastChannel = channelName;
                        AndroidBridge.updateMetadata(title, channelName);
                    }
                    
                    let isPlaying = false;
                    const isWatchPage = window.location.pathname.startsWith('/watch') || window.location.pathname.startsWith('/shorts') || window.location.pathname.startsWith('/live');
                    if (video && isWatchPage) {
                        isPlaying = !video.paused;
                    }
                    
                    if (isPlaying !== lastIsPlaying) {
                        lastIsPlaying = isPlaying;
                        AndroidBridge.updatePlaybackState(isPlaying);
                    }
                    
                    if (isAd) {
                        lastAdTime = Date.now();
                    }
                    
                    if (video && !video.paused && !isAd && (Date.now() - lastAdTime > 1500)) {
                        AndroidBridge.onTimeUpdate(video.currentTime);
                    }

                    if (!isAd) {
                        injectSponsorBlockStyles();
                        renderSegments();
                    } else {
                        const progressBar = document.querySelector('yt-chaptered-progress-bar-line') ||
                                            document.querySelector('.ytm-progress-bar-line') ||
                                            document.querySelector('ytm-progress-bar');
                        if (progressBar) {
                            const previewBar = progressBar.querySelector('#previewbar');
                            if (previewBar) {
                                previewBar.innerHTML = '';
                                delete previewBar.dataset.renderKey;
                            }
                        }
                    }

                    // Report player bounding rect for swipe-down gesture detection
                    const playerEl = document.querySelector('#player-container-id') ||
                                     document.querySelector('.player-container') ||
                                     document.querySelector('#movie_player') ||
                                     video;
                    if (playerEl) {
                        const r = playerEl.getBoundingClientRect();
                        let modalOpen = false;
                        const modalSelectors = [
                            'ytm-dialog-renderer',
                            'bottom-sheet-container',
                            'tp-yt-paper-dialog[aria-hidden="false"]',
                            '.ytm-bottom-sheet-layout',
                            'ytm-upsell-dialog-renderer'
                        ];
                        for (let i = 0; i < modalSelectors.length && !modalOpen; i++) {
                            const nodes = document.querySelectorAll(modalSelectors[i]);
                            for (let j = 0; j < nodes.length; j++) {
                                const el = nodes[j];
                                const st = window.getComputedStyle(el);
                                if (st.display === 'none' || st.visibility === 'hidden' || st.opacity === '0') continue;
                                const mr = el.getBoundingClientRect();
                                if (mr.width > 20 && mr.height > 20) {
                                    // Auto-dismiss app upsell dialogs whose CTA was hidden
                                    const txt = (el.textContent || '');
                                    if (txt.includes('Get the best experience') || txt.includes('Access all features and get a seamless experience')) {
                                        const closeBtn = el.querySelector('button[aria-label*="Close"], button[aria-label*="Dismiss"], button[aria-label*="Sulje"], .yt-spec-button-shape-next, button');
                                        if (closeBtn) { try { closeBtn.click(); continue; } catch(e) {} }
                                    }
                                    modalOpen = true;
                                    break;
                                }
                            }
                        }
                        const sig = Math.round(r.left) + ',' + Math.round(r.top) + ',' + Math.round(r.right) + ',' + Math.round(r.bottom) + ',' + modalOpen;
                        if (sig !== lastRectSig) {
                            lastRectSig = sig;
                            AndroidBridge.updatePlayerRect(r.left, r.top, r.right, r.bottom, modalOpen);
                        }
                    }
                } catch (e) {
                    console.error('SponsorBlock interval error:', e);
                }
            }, 250);
            window._sb_debug = true;

            function applyPreferredCaption() {
                const lang = window._sb_preferred_lang;
                if (!lang) return;

                const player = document.getElementById('movie_player');
                if (player && typeof player.setOption === 'function') {
                    const { videoId } = getInfo();
                    if (!videoId || videoId === window._sb_last_caption_video_id) return;

                    const tracklist = player.getOption('captions', 'tracklist');
                    if (tracklist && tracklist.length > 0) {
                        const targetTrack = tracklist.find(t => t.languageCode === lang) || 
                                           tracklist.find(t => t.languageCode.startsWith(lang));
                        
                        if (targetTrack) {
                            const currentTrack = player.getOption('captions', 'track') || {};
                            if (currentTrack.languageCode !== targetTrack.languageCode) {
                                player.setOption('captions', 'track', {'languageCode': targetTrack.languageCode});
                            }
                            window._sb_last_caption_video_id = videoId;
                        }
                    }
                }
            }
            
            setInterval(applyPreferredCaption, 5000);
        })();
    """.trimIndent()
}
