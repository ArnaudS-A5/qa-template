package com.example.qa.sync;

import org.openqa.selenium.JavascriptExecutor;

/** Suivi local au document, installé une seule fois. Ne mémorise ni URL ni contenu. */
final class RenderProbe {
	private RenderProbe() {}

	static final String INSTALL = """
			const key = Symbol.for('com.example.qa.render');
			if (!window[key]) {
			  const state = {pending: 0};
			  const fetch = window.fetch;
			  if (fetch) window.fetch = function(...args) {
			    const result = fetch.apply(this, args);
			    state.pending++;
			    const done = () => state.pending--;
			    result.then(done, done);
			    return result;
			  };
			  const send = XMLHttpRequest.prototype.send;
			  const tracked = new WeakSet();
			  XMLHttpRequest.prototype.send = function(...args) {
			    if (tracked.has(this)) return send.apply(this, args);
			    tracked.add(this);
			    state.pending++;
			    const done = () => {
			      if (tracked.delete(this)) state.pending--;
			      this.removeEventListener('loadend', done);
			    };
			    this.addEventListener('loadend', done);
			    try { return send.apply(this, args); }
			    catch (error) { done(); throw error; }
			  };
			  window[key] = state;
			}
			window[key].root = document.documentElement;
			""";

	static final String BUSY = """
			const state = window[Symbol.for('com.example.qa.render')];
			if (!state) return null;
			if (state.root !== document.documentElement) {
			  state.root = document.documentElement;
			  return true;
			}
			return state.pending > 0 || document.readyState === 'loading';
			""";

	static void install(JavascriptExecutor js) {
		js.executeScript(INSTALL);
	}

	static boolean busy(JavascriptExecutor js) {
		Object result = js.executeScript(BUSY);
		if (result == null) {
			// Nouveau contexte : réarmer puis sonder au prochain tour, sans rejouer la mutation.
			install(js);
			return true;
		}
		return Boolean.TRUE.equals(result);
	}
}
