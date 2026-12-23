/* KAMAY · Portadas del catálogo. Cada tienda mantiene una foto comprimida por servicio. */
(() => {
  'use strict';
  const bucket = 'kamay-service-photos';
  const maxBytes = 240 * 1024;
  const byId = id => document.getElementById(id);
  const filename = (shop, id) => shop + '/' + id + '.jpg';
  const fileList = new Map();
  const cache = new Map();
  let shop, request, epoch = 0;
  function reset() {
    epoch++;
    for (const file of cache.values()) if (file.url) URL.revokeObjectURL(file.url);
    cache.clear();
    fileList.clear();
    request = null;
  }
  function list(id, refresh = false) {
    if (!id) return Promise.resolve(false);
    if (shop !== id || refresh) {
      reset();
      shop = id;
    }
    if (request) return request;
    const current = epoch;
    request = (async () => {
      try {
        const {data,error} = await sb.rpc('kamay_service_photos', {p_shop:id});
        if (error || !Array.isArray(data)) throw error;
        if (current !== epoch) return false;
        for (const item of data) fileList.set(String(item.service_id), item.revision);
        return true;
      } catch {
        if (current === epoch) request = null;
        return false;
      }
    })();
    return request;
  }
  function getPhoto(id) {
    if (!fileList.has(id)) return Promise.resolve(null);
    if (cache.has(id)) return cache.get(id).promise;
    const item = {}, current = epoch;
    item.promise = (async () => {
      try {
        const {data,error} = await sb.storage.from(bucket).download(filename(shop,id), undefined, {cache:'no-store'});
        if (error || !data || !data.size || data.size > maxBytes || data.type.split(';')[0] !== 'image/jpeg') throw error;
        if (current !== epoch) return null;
        item.url = URL.createObjectURL(data);
        return item.url;
      } catch {
        if (current === epoch) cache.delete(id);
        return null;
      }
    })();
    cache.set(id,item);
    return item.promise;
  }
  function thumb(url, title) {
    const img = new Image();
    img.className = 'cut-thumb';
    img.alt = title;
    img.decoding = 'async';
    img.src = url;
    return img;
  }
  function inspect(url, title) {
    let dialog = byId('cutDialog');
    if (!dialog) {
      dialog = document.createElement('dialog');
      dialog.id = 'cutDialog';
      dialog.setAttribute('aria-labelledby','cutCaption');
      dialog.innerHTML = '<div><h3 id="cutCaption"></h3><button type="button" aria-label="Cerrar foto" autofocus>×</button></div><img alt="">';
      document.body.append(dialog);
      dialog.querySelector('button').onclick = () => dialog.close();
      dialog.onclick = e => { if (e.target === dialog) dialog.close(); };
      dialog.onclose = () => dialog.querySelector('img').removeAttribute('src');
    }
    dialog.querySelector('h3').textContent = title;
    dialog.querySelector('img').src = url;
    if (!dialog.open) dialog.showModal();
  }
  const lazy = 'IntersectionObserver' in window ? new IntersectionObserver(events => {
    for (const e of events) if (e.isIntersecting) {
      lazy.unobserve(e.target);
      e.target.loadCover?.();
    }
  },{rootMargin:'320px'}) : null;
  async function render(root, shopId, customer) {
    if (!root || !shopId) return;
    const cards = [...root.querySelectorAll('[data-cover-id]')];
    if (!cards.length) return;
    const ready = list(shopId);
    const current = epoch;
    if (!await ready || current !== epoch) return;
    for (const card of cards) {
      const id = card.dataset.coverId;
      if (!fileList.has(id) || !card.isConnected) continue;
      card.loadCover = async () => {
        const url = await getPhoto(id);
        if (!url || !card.isConnected || current !== epoch || card.classList.contains('has-cut-photo')) return;
        const name = card.querySelector(customer?'.option-name':'.card-title').textContent;
        const img = thumb(url, '');
        try { await img.decode(); } catch { return; }
        if (!card.isConnected || current !== epoch) return;
        if (customer) {
          const holder = document.createElement('div');
          holder.className = 'cut-option';
          const btn = document.createElement('button');
          btn.type = 'button';
          btn.className = 'cut-zoom';
          btn.setAttribute('aria-label','Ampliar foto de ' + name);
          btn.append(img);
          btn.onclick = () => inspect(url, name);
          card.replaceWith(holder);
          holder.append(btn,card);
        } else card.prepend(img);
        card.classList.add('has-cut-photo');
      };
      if (lazy) lazy.observe(card);
      else card.loadCover();
    }
  }
  async function jpeg(file) {
    if (!file || file.size > 20*1024*1024) throw Error('Elige una foto de hasta 20 MB.');
    if (!file.size || !/^image\/(jpeg|png|webp|heic|heif|avif)$/i.test(file.type))
      throw Error('Elige una foto en formato JPG, PNG o WebP.');
    const url = URL.createObjectURL(file);
    const canvas = document.createElement('canvas');
    const img = new Image();
    try {
      img.src = url;
      await img.decode();
      const w = img.naturalWidth, h = img.naturalHeight;
      if (!w || !h || Math.max(w/h,h/w) > 6) throw Error('Elige una foto menos panorámica.');
      const ctx = canvas.getContext('2d',{alpha:false});
      for (const [side,quality] of [[1200,.84],[1080,.74],[900,.71],[720,.67],[540,.60]]) {
        const scale = Math.min(1,side/Math.max(w,h));
        canvas.width = Math.max(1,Math.round(w*scale));
        canvas.height = Math.max(1,Math.round(h*scale));
        ctx.fillStyle = '#151515';
        ctx.fillRect(0,0,canvas.width,canvas.height);
        ctx.drawImage(img,0,0,canvas.width,canvas.height);
        const blob = await new Promise(done => canvas.toBlob(done,'image/jpeg',quality));
        if (blob && blob.type === 'image/jpeg' && blob.size && blob.size <= maxBytes) return blob;
      }
      throw Error('Prueba con una foto más pequeña.');
    } finally {
      URL.revokeObjectURL(url);
      img.removeAttribute('src');
      canvas.width = canvas.height = 1;
    }
  }
  const sheet = document.createElement('style');
  sheet.textContent = `
    #cutEditor [hidden],#cutEditor[hidden]{display:none!important}
    #cutEditor{margin:0 0 16px;padding:12px;background:var(--surface-2);border-radius:18px;display:grid;grid-template-columns:84px minmax(0,1fr);column-gap:14px;row-gap:8px;align-items:center}
    #cutImageBox{display:grid;place-items:center;height:84px;border:1px dashed var(--accent);border-radius:16px;background:var(--accent-soft);color:var(--accent);padding:0;width:100%;overflow:hidden}
    #cutImageBox:has(img:not([hidden])){border:none}
    #cutImageBox img,.cut-thumb{width:100%;height:100%;object-fit:cover;object-position:center;display:block}
    #cutPlaceholder{width:30px;height:30px}
    #cutEditor strong{font-size:15px;font-weight:650}
    #cutEditor p{font-size:12px;line-height:1.4;margin:4px 0 0;color:var(--text)}
    #cutEditor .cut-actions{display:flex;align-items:center;flex-wrap:wrap;gap:0 15px}
    #cutEditor .cut-actions button{color:var(--accent);font-size:13px;font-weight:700;padding:7px 0;min-height:36px;background:none;border:0}
    #cutEditor .cut-actions #cutRemove{color:var(--text-secondary,inherit);text-decoration:underline;text-underline-offset:3px}
    #cutEditor #cutStatus{grid-column:1/-1;font-size:12px;margin:0;color:var(--accent)}
    #servicesList .cut-thumb{width:72px;height:78px;border-radius:13px;flex:none}
    #servicesList .card-title{overflow-wrap:anywhere}
    #servicesContainer .cut-option{position:relative;min-width:0;display:flex;align-items:stretch;--photo-edge:clamp(58px,16vw,76px)}
    #servicesContainer .cut-option .option-item{padding-left:calc(var(--photo-edge) + 23px);min-height:calc(var(--photo-edge) + 18px)}
    #servicesContainer .cut-option .service-glyph{display:none}
    #servicesContainer .cut-option .option-check{flex:none}
    #servicesContainer .cut-zoom{position:absolute;z-index:1;left:10px;top:50%;transform:translateY(-50%);width:var(--photo-edge);height:var(--photo-edge);border:0;padding:0;border-radius:11px;overflow:hidden;background:var(--surface-2);cursor:zoom-in}
    .cut-zoom::after{content:'⤢';font-family:system-ui,sans-serif;position:absolute;right:3px;bottom:3px;width:21px;height:21px;display:grid;place-content:center;border-radius:7px;background:#000a;color:white;font-size:17px}
    #servicesContainer .cut-zoom:focus-visible,#cutImageBox:focus-visible{outline:3px solid var(--accent);outline-offset:2px}
    #servicesContainer .cut-option .option-meta>span{white-space:normal;overflow-wrap:anywhere;display:-webkit-box;-webkit-line-clamp:2;-webkit-box-orient:vertical}
    #servicesContainer .cut-option .option-meta{white-space:normal}
    #servicesContainer .cut-option .option-end{max-width:46%}
    #servicesContainer .cut-option .option-price{font-size:clamp(15px,4vw,20px);white-space:normal;overflow-wrap:anywhere;min-width:0}
    #servicesContainer{container:gallery/inline-size}
    @container gallery (max-width:335px){
      #servicesContainer .cut-option .option-item{flex-wrap:wrap;gap:4px;padding-right:8px}
      #servicesContainer .cut-option .option-left{flex-basis:100%}
      #servicesContainer .cut-option .option-end{justify-content:space-between;width:100%;max-width:100%}
    }
    #cutDialog{position:fixed;inset:0;margin:auto;padding:0;width:min(94vw,600px);max-height:90dvh;max-width:94vw;border-radius:20px;background:#121313;color:#fff;box-shadow:0 22px 90px #0008;border:1px solid #ffffff24;overflow:auto}
    #cutDialog::backdrop{background:#040505e6}
    #cutDialog>div{display:flex;align-items:center;justify-content:space-between;gap:12px;padding:9px 10px 9px 18px}
    #cutDialog h3{font-weight:600;line-height:1.24;font-size:17px;margin:0;overflow-wrap:anywhere;color:#fff}
    #cutDialog button{background:#ffffff17;border-radius:50%;width:42px;height:42px;border:0;color:#fff;font-size:26px;flex:none;line-height:1;display:grid;place-items:center}
    #cutDialog img{display:block;width:100%;height:auto;max-height:72dvh;object-fit:contain}
    @media (prefers-reduced-motion:no-preference){#cutDialog[open]{animation:cut-show .19s ease-out}.cut-thumb{animation:cut-show .2s ease-out}@keyframes cut-show{from{opacity:.2;transform:translateY(4px)}to{opacity:1;transform:none}}}
  `;
  document.head.append(sheet);
  let edit = null;
  function clear() {
    if (edit?.localUrl) URL.revokeObjectURL(edit.localUrl);
    edit = null;
    byId('cutPreview')?.removeAttribute('src');
    if (byId('cutInput')) byId('cutInput').value = '';
  }
  function start(shopId, id, owner) {
    clear();
    const block = byId('cutEditor');
    if (!block) return;
    block.hidden = !owner;
    if (!owner) return;
    const preview = byId('cutPreview'), status = byId('cutStatus'), choose = byId('cutChoose'),
      fileInput = byId('cutInput'), remove = byId('cutRemove'), save = byId('serviceSubmitBtn');
    const current = edit = {shopId,id:id || '',change:undefined,original:null,localUrl:null,busy:false};
    function update(note = '') {
      const has = !!current.localUrl || (current.change !== null && !!current.original);
      preview.hidden = !has;
      if (has) preview.src = current.localUrl || current.original;
      else preview.removeAttribute('src');
      byId('cutPlaceholder').toggleAttribute('hidden',has);
      choose.textContent = has ? 'Cambiar foto' : 'Añadir foto';
      remove.hidden = !has && current.change !== null;
      remove.textContent = current.change === null ? 'Deshacer' : 'Quitar';
      status.textContent = note;
      status.hidden = !note;
    }
    function locked(value) {
      choose.disabled = remove.disabled = current.busy = save.disabled = value;
    }
    choose.onclick = () => fileInput.click();
    byId('cutImageBox').onclick = () => {
      if (!current.busy && !preview.hidden) inspect(preview.src,byId('serviceName').value.trim()||'Foto del servicio');
      else if (!current.busy) fileInput.click();
    };
    fileInput.onchange = async () => {
      const file = fileInput.files?.[0];
      fileInput.value = '';
      if (!file || current.busy) return;
      locked(true);
      update('Preparando la foto…');
      try {
        const blob = await jpeg(file);
        if (edit !== current) return;
        if (current.localUrl) URL.revokeObjectURL(current.localUrl);
        current.localUrl = URL.createObjectURL(blob);
        current.change = blob;
        update('Lista para guardar · ' + Math.ceil(blob.size/1024) + ' KB');
      } catch (err) {
        if (edit === current) update(err instanceof DOMException ? 'No se pudo abrir. Prueba con una foto JPG.' : err.message);
      } finally { if (edit === current) locked(false); }
    };
    remove.onclick = () => {
      if (current.busy) return;
      if (current.localUrl) URL.revokeObjectURL(current.localUrl);
      current.localUrl = null;
      current.change = current.change === null || !current.stored ? undefined : null;
      update(current.change === null ? 'Se quitará al guardar el servicio.' : '');
    };
    byId('cutImageBox').disabled = false;
    locked(false);
    update();
    if (!id) return;
    locked(true);
    update('Buscando foto…');
    (async () => {
      const available = await list(shopId);
      if (edit !== current) return;
      current.stored = fileList.has(current.id);
      if (current.stored) current.original = await getPhoto(current.id);
      if (edit !== current) return;
      locked(false);
      if (!available || current.stored && !current.original) {
        update('Foto no disponible. Puedes guardar los demás datos sin cambiarla.');
        choose.disabled = true;
        byId('cutImageBox').disabled = true;
        return;
      }
      update();
    })();
  }
  async function persist(shopId, id) {
    const current = edit;
    if (!current || current.change === undefined) return;
    if (!id || current.shopId !== shopId || (current.id && current.id !== id)) throw Error('Servicio distinto');
    current.id = id;
    const target = filename(shopId, id), storage = sb.storage.from(bucket);
    const result = current.change === null
      ? await storage.remove([target])
      : await storage.upload(target,current.change,{contentType:'image/jpeg',upsert:true,cacheControl:'0'});
    if (result.error) throw result.error;
    if (current.change === null && !result.data?.length) {
      const check = await sb.rpc('kamay_service_photos',{p_shop:shopId});
      if (check.error || !Array.isArray(check.data) || check.data.some(x => x.service_id === id)) throw Error('No se pudo quitar');
    }
    if (shopId === shop) reset();
  }
  function beforeRender(root) {
    if (lazy && root) root.querySelectorAll('[data-cover-id]').forEach(el => lazy.unobserve(el));
  }
  window.KamayCovers = {list,render,beforeRender,start,clear,persist,reset,
    get busy() {return !!edit?.busy;},
    get changed() {return edit?.change !== undefined;}
  };
})();
