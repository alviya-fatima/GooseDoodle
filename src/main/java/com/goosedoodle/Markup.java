package com.goosedoodle;

/** Application markup. */
final class Markup {
    private static final String[] PARTS = {
        """
  <div class="paper-grain" aria-hidden="true"></div>

  <main id="app">
    <section id="screen-home" class="screen">
      <div class="home-inner">
        <header class="topbar home-topbar">
          <div class="brand">
            <svg class="brand-goose" viewBox="0 0 64 64" aria-hidden="true">
              <path d="M18 44c-6-4-8-12-4-18 3-5 9-7 14-5 3-6 10-9 16-7 7 3 9 11 6 17-2 5-7 7-9 12-2 5-9 8-15 6-3-1-5-3-8-5z" fill="#fdfaf0" stroke="#1d3557" stroke-width="3" stroke-linejoin="round"/>
              <path d="M44 24l14 4-13 6z" fill="#ff9f1c" stroke="#1d3557" stroke-width="3" stroke-linejoin="round"/>
              <circle cx="37" cy="24" r="4" fill="#1d3557"/>
              <path d="M30 54l-2 6M40 54l2 6" stroke="#ff9f1c" stroke-width="3" stroke-linecap="round"/>
            </svg>
            <div class="brand-text">
              <h1>GooseDoodle<span class="brand-dot">.</span></h1>
            </div>
          </div>
          <div class="topbar-note">2–10 players <span class="dot">·</span> no account needed</div>
        </header>

        <div class="home-grid">
          <section class="card home-card tilt-a" aria-labelledby="make-title">
            <div class="card-head">
              <h2 id="make-title" class="card-title">Make a room</h2>
              <span class="goose-note">be the host!</span>
            </div>
            <label class="field-label" for="name-input">Your nickname</label>
            <input id="name-input" class="text-input" type="text" maxlength="16" placeholder="e.g. SirHonksALot" autocomplete="off" spellcheck="false">
            <span class="field-label">Pick an avatar</span>
            <div id="avatar-grid" class="avatar-grid" role="listbox" aria-label="Avatar picker"></div>
            <span id="privacy-label" class="field-label">Who can join?</span>
            <div class="privacy-row" role="group" aria-labelledby="privacy-label">
              <button id="privacy-private" class="privacy-btn active" type="button" data-privacy="private" aria-pressed="true">
                <span class="privacy-icon" aria-hidden="true">🔒</span>
                <span class="privacy-text"><b>Private</b><small>code only</small></span>
              </button>
              <button id="privacy-public" class="privacy-btn" type="button" data-privacy="public" aria-pressed="false">
                <span class="privacy-icon" aria-hidden="true">🌍</span>
                <span class="privacy-text"><b>Public</b><small>anyone can join</small></span>
              </button>
            </div>
            <button id="btn-create" class="btn btn-primary btn-xl" type="button">Create private room</button>
          </section>

          <section class="card home-card join-card tilt-b" aria-labelledby="join-title">
            <div class="card-head">
              <h2 id="join-title" class="card-title">Join the flock</h2>
              <span class="goose-note">got a code?</span>
            </div>
            <div class="join-row">
              <input id="code-input" class="text-input code-input" type="text" maxlength="4" placeholder="CODE" autocomplete="off" spellcheck="false" aria-label="Room code">
              <button id="btn-join" class="btn btn-secondary btn-lg" type="button">Join room</button>
            </div>
            <div class="or-row"><span>or</span></div>
            <button id="btn-join-public" class="btn sticker-sky btn-xl" type="button">Join a public room 🌍</button>
          </section>
        </div>
      </div>

      <button id="mascot" class="mascot" type="button" title="the goose. click to honk." aria-label="Honk the goose">
        <svg viewBox="0 0 200 200" aria-hidden="true">
          <ellipse cx="100" cy="182" rx="58" ry="12" fill="rgba(29,53,87,.16)"/>
          <g id="goose-body-group">
            <ellipse cx="92" cy="140" rx="60" ry="40" fill="#fdfaf0" stroke="#1d3557" stroke-width="5"/>
            <ellipse cx="70" cy="138" rx="26" ry="18" fill="#eef0ea" stroke="#1d3557" stroke-width="5"/>
            <path d="M150 140c10 2 18 8 16 18" fill="none" stroke="#1d3557" stroke-width="5" stroke-linecap="round"/>
            <path d="M78 174l-6 14M104 174l6 14" stroke="#ff9f1c" stroke-width="7" stroke-linecap="round"/>
          </g>
          <g id="goose-head" style="transform-origin:120px 92px">
            <path d="M108 132c-8-16-14-30-8-48 5-16 22-26 38-20 15 5 24 22 18 38-4 11-14 16-16 26" fill="#fdfaf0" stroke="#1d3557" stroke-width="5" stroke-linejoin="round"/>
            <circle cx="132" cy="66" r="30" fill="#fdfaf0" stroke="#1d3557" stroke-width="5"/>
            <path id="goose-beak" d="M158 66l26 7-24 11z" fill="#ff9f1c" stroke="#1d3557" stroke-width="5" stroke-linejoin="round"/>
            <g class="goose-eyes">
              <circle cx="126" cy="58" r="11" fill="#ffffff" stroke="#1d3557" stroke-width="4"/>
              <circle id="goose-pupil-l" cx="128" cy="58" r="5" fill="#1d3557"/>
              <circle cx="146" cy="62" r="9" fill="#ffffff" stroke="#1d3557" stroke-width="4"/>
              <circle id="goose-pupil-r" cx="148" cy="62" r="4" fill="#1d3557"/>
            </g>
            <circle cx="116" cy="74" r="5" fill="#ffb3ba" opacity=".8"/>
          </g>
        </svg>
      </button>
      <div id="mascot-bubble" class="mascot-bubble" role="status" aria-live="polite"></div>
    </section>

    <section id="screen-lobby" class="screen hidden">
      <div class="lobby-inner">
        <header class="topbar lobby-top">
          <div class="brand brand-small">
            <svg class="brand-goose" viewBox="0 0 64 64" aria-hidden="true">
              <path d="M18 44c-6-4-8-12-4-18 3-5 9-7 14-5 3-6 10-9 16-7 7 3 9 11 6 17-2 5-7 7-9 12-2 5-9 8-15 6-3-1-5-3-8-5z" fill="#fdfaf0" stroke="#1d3557" stroke-width="3" stroke-linejoin="round"/>
              <path d="M44 24l14 4-13 6z" fill="#ff9f1c" stroke="#1d3557" stroke-width="3" stroke-linejoin="round"/>
              <circle cx="37" cy="24" r="4" fill="#1d3557"/>
              <path d="M30 54l-2 6M40 54l2 6" stroke="#ff9f1c" stroke-width="3" stroke-linecap="round"/>
            </svg>
            <div class="brand-text">
              <h1>GooseDoodle<span class="brand-dot">.</span></h1>
            </div>
          </div>
          <div class="topbar-actions">
            <span id="lobby-privacy" class="privacy-pill is-private">🔒 private room</span>
            <button id="btn-leave-lobby" class="btn mini btn-ghost" type="button">Leave</button>
          </div>
        </header>

        <div class="room-pill">
          <span class="room-label">room code</span>
          <span id="lobby-code" class="room-code">ABCD</span>
          <button id="btn-copy" class="btn mini sticker-goose" type="button">Copy invite link</button>
        </div>
        <p id="lobby-share-hint" class="field-hint center">Share the code so friends can join.</p>

        <div class="lobby-grid">
          <section class="card lobby-players-card tilt-a">
            <div class="card-head">
              <h2 class="card-title">Players</h2>
              <span id="lobby-count" class="count-pill">1/10</span>
            </div>
            <div id="lobby-players" class="lobby-players"></div>
          </section>

          <section class="card lobby-settings-card tilt-b">
            <div class="card-head">
              <h2 class="card-title">Game settings</h2>
              <span class="goose-note">the host can tweak these</span>
            </div>
            <div class="setting-row">
              <div>
                <div class="setting-name">Rounds</div>
                <div class="setting-desc">how many times everyone draws</div>
              </div>
              <div class="stepper">
                <button type="button" class="stepper-btn" data-setting="rounds" data-delta="-1" aria-label="Fewer rounds">−</button>
                <span id="rounds-val" class="stepper-val">3</span>
                <button type="button" class="stepper-btn" data-setting="rounds" data-delta="1" aria-label="More rounds">+</button>
              </div>
            </div>
            <div class="setting-row">
              <div>
                <div class="setting-name">Draw time</div>
                <div class="setting-desc">seconds per turn</div>
              </div>
              <div class="stepper">
                <button type="button" class="stepper-btn" data-setting="time" data-delta="-1" aria-label="Less time">−</button>
                <span id="time-val" class="stepper-val">80s</span>
                <button type="button" class="stepper-btn" data-setting="time" data-delta="1" aria-label="More time">+</button>
              </div>
            </div>
            <div class="lobby-cta">
              <button id="btn-start" class="btn btn-primary btn-xl" type="button">Start game</button>
              <p id="lobby-wait" class="muted hidden">Waiting for the host to start...</p>
              <p id="lobby-need" class="muted hidden">Share the code. At least 2 players are needed to start.</p>
            </div>
          </section>
        </div>
      </div>
    </section>

    <section id="screen-game" class="screen hidden">
      <header class="game-top">
        <div class="brand brand-mini" aria-hidden="true">
          <svg class="brand-goose" viewBox="0 0 64 64" aria-hidden="true">
            <path d="M18 44c-6-4-8-12-4-18 3-5 9-7 14-5 3-6 10-9 16-7 7 3 9 11 6 17-2 5-7 7-9 12-2 5-9 8-15 6-3-1-5-3-8-5z" fill="#fdfaf0" stroke="#1d3557" stroke-width="3" stroke-linejoin="round"/>
            <path d="M44 24l14 4-13 6z" fill="#ff9f1c" stroke="#1d3557" stroke-width="3" stroke-linejoin="round"/>
            <circle cx="37" cy="24" r="4" fill="#1d3557"/>
            <path d="M30 54l-2 6M40 54l2 6" stroke="#ff9f1c" stroke-width="3" stroke-linecap="round"/>
          </svg>
        </div>
        <div class="round-pill">Round <b id="round-now">1</b>/<b id="round-total">3</b></div>
        <div class="word-bar">
          <div id="word-display" class="word-display">····</div>
          <div id="word-sub" class="word-sub"></div>
        </div>
        <div class="game-actions">
          <div class="timer-ring" id="timer-ring">
            <svg viewBox="0 0 44 44" aria-hidden="true">
              <circle class="ring-bg" cx="22" cy="22" r="18"></circle>
              <circle id="timer-arc" class="ring-fg" cx="22" cy="22" r="18"></circle>
            </svg>
            <span id="timer-text" class="timer-text">80</span>
          </div>
          <button id="btn-mute" class="icon-btn" type="button" title="Mute / unmute sound" aria-label="Mute or unmute sound"><span id="mute-icon">🔊</span></button>
          <button id="btn-leave-game" class="btn mini btn-ghost" type="button">Leave</button>
        </div>
      </header>

      <div class="game-layout">
        <aside class="card players-panel">
          <div class="card-head">
            <h3 class="card-title">Players</h3>
          </div>
          <ul id="game-players" class="game-players"></ul>
        </aside>

        <section class="board-col">
          <div class="canvas-wrap">
            <canvas id="draw-canvas" width="900" height="600"></canvas>
            <div id="turn-banner" class="turn-banner hidden">
              <div class="turn-banner-card">
                <div id="turn-banner-text"></div>
                <div id="turn-banner-sub" class="turn-banner-sub"></div>
              </div>
            </div>
          </div>
          <div id="toolbar" class="toolbar card hidden">
            <div class="tool-group">
              <span class="tool-label">Colors</span>
              <div id="palette" class="palette"></div>
            </div>
            <div class="tool-group">
              <span class="tool-label">Brush size</span>
              <div id="sizes" class="sizes"></div>
            </div>
            <div class="tool-actions">
              <button id="btn-eraser" class="tool-btn" type="button" title="Eraser">Eraser</button>
              <button id="btn-undo" class="tool-btn" type="button" title="Undo stroke">Undo</button>
              <button id="btn-clear" class="tool-btn" type="button" title="Clear canvas">Clear</button>
            </div>
          </div>
        </section>

        <aside class="card chat-panel">
          <div class="card-head">
            <h3 class="card-title">Guesses</h3>
            <span class="goose-note">be nice, have fun</span>
          </div>
          <div id="chat-log" class="chat-log"></div>
          <div id="guess-note" class="guess-note hidden"></div>
          <form id="guess-form" class="guess-form" autocomplete="off">
            <input id="guess-input" class="guess-input" type="text" maxlength="80" placeholder="Type your guess..." spellcheck="false">
            <button id="btn-guess" class="btn btn-secondary btn-sm" type="submit">Send</button>
          </form>
        </aside>
      </div>
    </section>
  </main>

  <div id="overlay-word" class="overlay hidden">
    <div class="modal card word-modal">
      <span class="tape tape-tl" aria-hidden="true"></span>
      <h2 class="modal-title">Your turn to draw!</h2>
      <p class="muted">Pick a word for everyone else to guess.</p>
      <div id="word-choices" class="word-choices"></div>
      <p id="choose-count" class="choose-count muted"></p>
    </div>
  </div>

  <div id="overlay-results" class="overlay hidden">
    <canvas id="confetti-canvas"></canvas>
    <div class="modal card results-modal">
      <h2 class="results-title">🏆 Game over!</h2>
      <div id="results-podium" class="results-podium"></div>
      <div id="results-list" class="results-list"></div>
      <div id="results-actions" class="results-actions"></div>
      <p id="results-wait" class="muted hidden">Waiting for the host...</p>
    </div>
  </div>

  <div id="overlay-disconnect" class="overlay hidden">
    <div class="modal card disconnect-modal">
      <h2 class="modal-title">The connection flew away</h2>
      <p class="muted">The server went quiet or your internet took a nap. Start it again with <code>node server.js</code> if you're hosting.</p>
      <button id="btn-reload" class="btn btn-primary btn-lg" type="button">Back to home</button>
    </div>
  </div>

  <div id="toast-wrap" class="toast-wrap" aria-live="polite"></div>

"""
    };

    static final String HTML = String.join("", PARTS);

    private Markup() {
    }
}
