// Corre SIN pantalla, cada ~15 min (WorkManager de Android), aunque la app esté cerrada.
// No hay DOM ni localStorage: usa fetch, regex y CapacitorKV / CapacitorNotifications.
const ICONOS = ["✅", "⚠️", "🟠", "🔴"];
const TITULOS = ["Sin peligro ahora", "Atento: llueve en las sierras", "Salí del agua", "PELIGRO: salí ya y subí alto"];
const DEPTO = {"capilla del monte":"punilla","cosquin":"punilla","tanti":"punilla","icho cruz":"punilla","san antonio de arredondo":"punilla","villa carlos paz":"punilla","rio ceballos":"colon","unquillo":"colon","mina clavero":"san alberto","nono":"san alberto","los reartes":"calamuchita","santa rosa de calamuchita":"calamuchita"};

function leer(k, def) { try { const r = CapacitorKV.get(k); return r && r.value ? JSON.parse(r.value) : def; } catch (e) { return def; } }
function guardar(k, v) { try { CapacitorKV.set(k, JSON.stringify(v)); } catch (e) {} }
function avisar(titulo, cuerpo) { CapacitorNotifications.schedule([{ id: Math.floor(Math.random() * 2000000000), title: titulo, body: cuerpo }]); }
function norm(s) { return String(s).toLowerCase().normalize("NFD").replace(/[\u0300-\u036f]/g, "").trim(); }
function suma(a, i, j) { let s = 0; for (let k = Math.max(0, i); k < Math.min(a.length, j); k++) s += a[k] || 0; return s; }
function tag(s, n) { const m = new RegExp("<" + n + ">([\\s\\S]*?)</" + n + ">").exec(s); return m ? m[1].replace(/<!\[CDATA\[|\]\]>/g, "").trim() : ""; }

async function revisarLluvia(p) {
  const estado = leer("estado", {});
  const lat = p.bal.map(b => b.cabLat).join(","), lon = p.bal.map(b => b.cabLon).join(",");
  const r = await fetch("https://api.open-meteo.com/v1/forecast?latitude=" + lat + "&longitude=" + lon + "&hourly=precipitation&past_days=4&forecast_days=2&timezone=GMT");
  let d = await r.json(); if (!Array.isArray(d)) d = [d];
  p.bal.forEach((b, i) => {
    const h = d[i] && d[i].hourly; if (!h) return;
    const ahora = Date.now();
    let n = h.time.findIndex(t => new Date(t + "Z").getTime() > ahora); if (n < 0) n = h.time.length;
    const q = h.precipitation, ult3 = suma(q, n - 3, n), prox3 = suma(q, n, n + 3), prev72 = suma(q, n - 75, n - 3);
    let lv = p.umbral.filter(u => ult3 + prox3 >= u).length;
    if (lv > 0 && prev72 >= p.suelo) lv = Math.min(3, lv + 1);
    const prev = estado[b.nom] || { lv: 0, t: 0 };
    const subio = lv > prev.lv, recordar = lv >= 2 && ahora - prev.t > 3 * 3600e3;
    if (lv >= 1 && (subio || recordar)) {
      const donde = ult3 >= 1 ? "Está lloviendo río arriba (" + ult3.toFixed(0) + " mm en 3 h)." : "Se espera lluvia río arriba en las próximas horas (" + prox3.toFixed(0) + " mm).";
      avisar(ICONOS[lv] + " " + b.nom + ": " + TITULOS[lv], donde + " El agua podría llegar en " + b.tv + " h o menos, aunque ahí haya sol.");
      estado[b.nom] = { lv: lv, t: ahora };
    } else {
      estado[b.nom] = { lv: lv, t: lv < 1 ? 0 : prev.t };
    }
  });
  guardar("estado", estado);
}

async function revisarSMN(p) {
  const xml = await (await fetch("https://ssl.smn.gob.ar/CAP/AR.php")).text();
  const vistos = leer("vistos", []);
  const re = /<item>([\s\S]*?)<\/item>/g; let m;
  while ((m = re.exec(xml))) {
    const it = m[1], link = tag(it, "link"), desc = tag(it, "description"), titulo = tag(it, "title");
    if (link.indexOf("avisocortoplazo") < 0) continue;
    const c = /CORDOBA:\s*([^.]*)\./i.exec(desc); if (!c) continue;
    const t = /(\d{4})_(\d{2})_(\d{2})_(\d{2})(\d{2})_cap/.exec(link);
    if (t && Date.now() - Date.UTC(+t[1], +t[2] - 1, +t[3], +t[4], +t[5]) > 12 * 3600e3) continue;
    const deptos = c[1].split(" - ").map(x => norm(x));
    p.bal.forEach(b => {
      const dep = DEPTO[norm(b.nom)];
      const clave = b.nom + "|" + link;
      if (dep && deptos.indexOf(dep) >= 0 && vistos.indexOf(clave) < 0) {
        avisar("🚨 Aviso del SMN en " + b.nom, titulo + ". Afecta: " + c[1].trim() + ". Revisá el río y seguí a Defensa Civil.");
        vistos.push(clave);
      }
    });
  }
  guardar("vistos", vistos.slice(-100));
}

addEventListener("revisarCrecidas", (resolve, reject) => {
  const p = leer("prefs", null);
  if (!p || !p.bal || !p.bal.length) { resolve(); return; }
  revisarLluvia(p).catch(e => console.error("lluvia: " + e))
    .then(() => revisarSMN(p)).catch(e => console.error("smn: " + e))
    .then(() => resolve());
});
addEventListener("guardarPrefs", (resolve, reject, args) => { try { guardar("prefs", args); resolve(); } catch (e) { reject(e); } });
addEventListener("probar", (resolve) => { avisar("🔔 alertacrecidasCBA", "Prueba: los avisos en segundo plano funcionan."); resolve(); });
