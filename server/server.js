// Server GPS Keluarga: node server.js  (butuh Node 18+, npm i express)
const express = require('express'), fs = require('fs'), crypto = require('crypto');
const PORT = process.env.PORT || 3000;
const ADMIN = process.env.ADMIN_PASSWORD || 'ganti-ini';
const FILE = 'data.json', KEEP_DAYS = 30;
let db = { members: {} };
try { db = JSON.parse(fs.readFileSync(FILE)); } catch {}
const save = () => fs.writeFileSync(FILE, JSON.stringify(db));
setInterval(save, 10000);

const app = express();
app.use(express.json());
const admin = (q, s, n) => q.get('x-admin-key') === ADMIN ? n() : s.status(401).json({ error: 'unauthorized' });
const byToken = (q) => Object.values(db.members).find(m => m.token === (q.get('authorization') || '').replace('Bearer ', ''));

// Admin: buat undangan (isi QR = {"s":server,"t":token})
app.post('/api/admin/invite', admin, (q, s) => {
  const id = crypto.randomUUID(), token = crypto.randomBytes(24).toString('hex');
  db.members[id] = { id, name: (q.body.name || 'Anggota').slice(0, 40), token, last: null, history: [] };
  const server = process.env.PUBLIC_URL || `${q.protocol}://${q.get('host')}`;
  save(); s.json({ id, qr: JSON.stringify({ s: server, t: token }) });
});
app.get('/api/admin/members', admin, (q, s) =>
  s.json(Object.values(db.members).map(({ id, name, last }) => ({ id, name, last }))));
app.get('/api/admin/history/:id', admin, (q, s) => {
  const m = db.members[q.params.id]; if (!m) return s.sendStatus(404);
  const since = Date.now() - (+q.query.days || 7) * 864e5;
  s.json(m.history.filter(p => p.ts >= since));
});
app.delete('/api/admin/members/:id', admin, (q, s) => { delete db.members[q.params.id]; save(); s.sendStatus(204); });

// Klien
app.get('/api/me', (q, s) => { const m = byToken(q); m ? s.json({ name: m.name }) : s.sendStatus(401); });
app.post('/api/location', (q, s) => {
  const m = byToken(q); if (!m) return s.sendStatus(401);
  const { lat, lng, acc } = q.body;
  if (typeof lat !== 'number' || typeof lng !== 'number') return s.sendStatus(400);
  const p = { lat, lng, acc: acc || 0, ts: q.body.ts || Date.now() };
  m.last = p; m.history.push(p);
  const cut = Date.now() - KEEP_DAYS * 864e5;
  if (m.history.length > 5000 || m.history[0].ts < cut) m.history = m.history.filter(x => x.ts >= cut).slice(-5000);
  s.sendStatus(204);
});

// Panel admin
app.get('/', (q, s) => s.type('html').send(`<!doctype html><meta charset=utf-8>
<meta name=viewport content="width=device-width,initial-scale=1"><title>GPS Keluarga</title>
<link rel=stylesheet href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css">
<script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
<script src="https://cdnjs.cloudflare.com/ajax/libs/qrcodejs/1.0.0/qrcode.min.js"></script>
<style>body{margin:0;font:14px system-ui}#map{height:55vh}#side{padding:10px}
.m{display:flex;justify-content:space-between;align-items:center;padding:8px 0;border-bottom:1px solid #ddd}
button{padding:6px 10px;margin-left:4px}#qr{margin:10px 0}</style>
<div id=map></div><div id=side><button onclick=inv()>+ Undang anggota</button><div id=qr></div><div id=list></div></div>
<script>
let key=sessionStorage.k||(sessionStorage.k=prompt('Password admin'));
const H={'x-admin-key':key,'Content-Type':'application/json'};
const map=L.map('map').setView([-2.5,118],5);
L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png',{attribution:'© OpenStreetMap'}).addTo(map);
let marks={},line;
const ago=t=>{const m=Math.round((Date.now()-t)/6e4);return m<1?'baru saja':m<60?m+' mnt lalu':Math.round(m/60)+' jam lalu'};
async function load(){
  const r=await fetch('/api/admin/members',{headers:H});
  if(r.status==401){sessionStorage.clear();location.reload();return}
  const ms=await r.json();let h='',pts=[];
  ms.forEach(m=>{
    if(m.last){const ll=[m.last.lat,m.last.lng];pts.push(ll);
      marks[m.id]?marks[m.id].setLatLng(ll):marks[m.id]=L.marker(ll).addTo(map);
      marks[m.id].bindTooltip(m.name,{permanent:true});}
    h+='<div class=m><span><b>'+m.name+'</b><br>'+(m.last?ago(m.last.ts):'belum ada data')+'</span><span>'
      +'<button onclick="hist(\\''+m.id+'\\')">7 hari</button><button onclick="del(\\''+m.id+'\\')">Hapus</button></span></div>';
  });
  list.innerHTML=h;if(!load.f&&pts.length){map.fitBounds(pts,{padding:[40,40]});load.f=1}
}
async function inv(){const n=prompt('Nama anggota');if(!n)return;
  const r=await(await fetch('/api/admin/invite',{method:'POST',headers:H,body:JSON.stringify({name:n})})).json();
  qr.innerHTML='';new QRCode(qr,{text:r.qr,width:200,height:200});load();}
async function hist(id){const p=await(await fetch('/api/admin/history/'+id+'?days=7',{headers:H})).json();
  if(line)line.remove();if(!p.length)return alert('Belum ada riwayat');
  line=L.polyline(p.map(x=>[x.lat,x.lng]),{color:'red'}).addTo(map);map.fitBounds(line.getBounds());}
async function del(id){if(confirm('Hapus anggota ini?')){await fetch('/api/admin/members/'+id,{method:'DELETE',headers:H});
  if(marks[id]){marks[id].remove();delete marks[id]}load();}}
load();setInterval(load,10000);
</script>`));

app.listen(PORT, () => console.log('Server jalan di port', PORT));
