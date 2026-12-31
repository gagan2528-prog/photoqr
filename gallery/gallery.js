(function () {
  var cfg = window.PHOTOQR;
  var code = new URLSearchParams(location.search).get("e");
  var title = document.getElementById("title");
  var status = document.getElementById("status");
  var grid = document.getElementById("grid");
  var shown = new Map();

  if (!code) { status.textContent = "QR code dobara scan karo."; return; }

  function publicUrl(path) {
    return cfg.supabaseUrl + "/storage/v1/object/public/photos/" +
      path.split("/").map(encodeURIComponent).join("/");
  }

  function card(path) {
    var url = publicUrl(path);
    var fig = document.createElement("figure");
    var open = document.createElement("a");
    open.href = url; open.target = "_blank"; open.rel = "noopener";
    var img = document.createElement("img");
    img.src = url; img.loading = "lazy"; img.alt = "Photo";
    open.appendChild(img);
    var save = document.createElement("a");
    save.className = "save";
    save.href = url + "?download=" + encodeURIComponent(path.split("/").pop());
    save.textContent = "Download";
    fig.appendChild(open); fig.appendChild(save);
    return fig;
  }

  function render(paths) {
    var wanted = new Set(paths);
    shown.forEach(function (el, p) { if (!wanted.has(p)) { el.remove(); shown.delete(p); } });
    // paths: newest first. Purani ton shuru karke upar jodo.
    for (var i = paths.length - 1; i >= 0; i--) {
      if (!shown.has(paths[i])) {
        var el = card(paths[i]);
        shown.set(paths[i], el);
        grid.prepend(el);
      }
    }
  }

  function load() {
    fetch(cfg.supabaseUrl + "/rest/v1/rpc/get_gallery", {
      method: "POST",
      headers: { apikey: cfg.anonKey, "Content-Type": "application/json" },
      body: JSON.stringify({ p_code: code })
    }).then(function (r) {
      if (!r.ok) throw new Error(r.status);
      return r.json();
    }).then(function (data) {
      if (!data) { status.textContent = "Eh gallery nahi mili."; render([]); return; }
      title.textContent = data.name;
      document.title = data.name;
      render(data.photos);
      status.textContent = data.photos.length
        ? data.photos.length + " photos · navian apne aap aaungian"
        : "Photos aaun wali ne…";
    }).catch(function () {
      status.textContent = "Connection di dikkat. Dobara koshish ho rahi hai…";
    }).finally(function () { setTimeout(load, 8000); });
  }
  load();
})();
