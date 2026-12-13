const $=s=>document.querySelector(s);
let catalog=null, book="OT01", chapter=1, translation="kjv1769", compare=false, currentVerses=[];
const collectionLabel=id=>({"hebrew_bible":"OLD TESTAMENT","kjv_apocrypha":"KJV APOCRYPHA","new_testament":"NEW TESTAMENT","web_additional_apocrypha":"ADDITIONAL APOCRYPHA","septuagint_additions":"SEPTUAGINT GREEK ADDITIONS"})[id]||"SCRIPTURE";
async function api(path,opts){const r=await fetch(path,opts);const j=await r.json();if(!r.ok||j.error)throw Error(j.error||"Request failed");return j}
function toast(s){const t=$("#toast");t.textContent=s;t.classList.add("show");setTimeout(()=>t.classList.remove("show"),2100)}
function selectedBook(){for(const g of catalog.groups){const b=g.books.find(x=>x.book_id===book);if(b)return {...b,group:g.name}}}
function setView(v){["reader","search","saved","plans","updates"].forEach(x=>$("#"+x+"View").classList.toggle("hidden",x!==v));document.querySelectorAll(".navtab").forEach(x=>x.classList.toggle("active",x.dataset.view===v));if(v==="saved")loadSaved();if(v==="reader")loadChapter();if(v==="plans")loadPlan();if(v==="updates")loadUpdateSettings();$("#sidebar").classList.remove("open")}
async function init(){
 catalog=await api("/api/catalog");
 $("#edition").innerHTML=catalog.translations.map(t=>`<option value="${t.translation_id}" ${t.verse_count===0?"disabled":""}>${t.name}${t.is_default?" · Default":t.verse_count===0?" · Text not imported":""}</option>`).join("");
 $("#edition").value=translation;
 $("#bookSelect").innerHTML=catalog.groups.map(g=>`<optgroup label="${g.name}">${g.books.map(b=>`<option value="${b.book_id}">${b.title}</option>`).join("")}</optgroup>`).join("");
 $("#bookSelect").value=book;
 renderChapters(); await loadChapter();
}
function renderChapters(){
 const b=selectedBook();let n=1;
 try{n=Math.max(1,parseInt((b.chapters_by_translation||{})[translation]||b.chapters)||1)}catch{}
 $("#chapterGrid").innerHTML=Array.from({length:n},(_,i)=>`<button data-ch="${i+1}" class="${i+1===chapter?"active":""}">${i+1}</button>`).join("");
 $("#chapterGrid").querySelectorAll("button").forEach(x=>x.onclick=()=>{chapter=+x.dataset.ch;loadChapter()});
}
let studyState={notes:[],highlights:[]};
function verseMarkup(v){
 const range=v.verse_display || (v.verse_end&&v.verse_end>v.verse?`${v.verse}–${v.verse_end}`:v.verse);
 const h=studyState.highlights.find(x=>x.verse_id===v.verse_id);
 const n=studyState.notes.find(x=>x.verse_id===v.verse_id);
 return `<p class="verse ${h?`highlight-${h.color}`:""}"><sup class="vnum">${range}</sup>${escapeHtml(v.text)} <span class="verse-tools"><button data-save="${v.verse_id}">☆ Save</button><button data-note="${v.verse_id}">${n?"✎ Edit note":"✎ Note"}</button><button data-highlight="${v.verse_id}" data-color="${h?.color||""}">${h?"▣ Highlight":"▧ Mark"}</button><button data-crossref="${v.verse_id}">↗ References</button></span></p>`;
}
function escapeHtml(s){return String(s).replace(/[&<>"']/g,c=>({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"}[c]))}
async function loadChapter(){
 try{
 const b=selectedBook();renderChapters();
 const data=await api(`/api/chapter?book=${encodeURIComponent(book)}&chapter=${chapter}&translation=${translation}`);
 studyState=await api("/api/study");
 currentVerses=data.verses;
 $("#crumbBook").textContent=b.title.toUpperCase();$("#collectionLabel").textContent=collectionLabel(b.collection_id);
 $("#chapterTitle").textContent=`${b.title} ${chapter}`;
 const tr=catalog.translations.find(t=>t.translation_id===translation);
 $("#editionLabel").textContent=tr.name;
 let markup=data.verses.map(v=>verseMarkup(v)).join("");
 if(compare && translation!=="kjv1769"){
  const k=await api(`/api/chapter?book=${book}&chapter=${chapter}&translation=kjv1769`);
  markup=`<div class="comparegrid"><section><div class="comparelabel">${escapeHtml(tr.abbreviation)}</div>${markup}</section><section><div class="comparelabel">KJV 1769</div>${k.verses.map(v=>`<p class="verse"><sup class="vnum">${v.verse}</sup>${escapeHtml(v.text)}</p>`).join("")}</section></div>`;
 }else if(compare && translation==="kjv1769"){
  const w=await api(`/api/chapter?book=${book}&chapter=${chapter}&translation=web_classic`);
  markup=`<div class="comparegrid"><section><div class="comparelabel">KJV 1769</div>${markup}</section><section><div class="comparelabel">WEB CLASSIC</div>${w.verses.map(v=>`<p class="verse"><sup class="vnum">${v.verse}</sup>${escapeHtml(v.text)}</p>`).join("")}</section></div>`;
 }
 $("#scripture").innerHTML=markup;
 $("#scripture").querySelectorAll("[data-save]").forEach(btn=>btn.onclick=()=>openStudyEditor("bookmark",+btn.dataset.save,btn));
 $("#scripture").querySelectorAll("[data-note]").forEach(btn=>btn.onclick=()=>openStudyEditor("note",+btn.dataset.note,btn));
 $("#scripture").querySelectorAll("[data-highlight]").forEach(btn=>btn.onclick=()=>toggleHighlight(+btn.dataset.highlight,btn.dataset.color));
 $("#scripture").querySelectorAll("[data-crossref]").forEach(btn=>btn.onclick=()=>showCrossrefs(+btn.dataset.crossref));
 $("#prevBtn").disabled=chapter<=1;$("#prevBottom").disabled=chapter<=1;
 $("#nextBtn").disabled=chapter>=data.max_chapter;$("#nextBottom").disabled=chapter>=data.max_chapter;
 await api("/api/history",{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify({translation,book,chapter,last_verse:data.verses.at(-1)?.verse})});
 $("#chapterGrid").querySelectorAll("button").forEach(x=>x.classList.toggle("active",+x.dataset.ch===chapter));
 }catch(e){$("#scripture").innerHTML=`<p class="loading">${escapeHtml(e.message)}</p>`;$("#prevBtn").disabled=true;$("#nextBtn").disabled=true}
}
async function showCrossrefs(id){
 const panel=$("#crossRefPanel"),out=$("#crossRefResults");panel.hidden=false;out.innerHTML='<p class="loading">Looking up verified references…</p>';
 try{const d=await api(`/api/crossrefs?verse_id=${id}`);out.innerHTML=d.references.length?d.references.map(r=>`<div class="crossref-item"><button class="crossref-jump" data-book="${escapeHtml(r.book_id)}" data-chapter="${r.chapter}" data-verse="${r.verse_id}"><strong>${escapeHtml(r.title)} ${r.chapter}:${r.verse}</strong></button><p>${escapeHtml(r.text)}</p><small>${escapeHtml(r.source)}${r.notes?" · "+escapeHtml(r.notes):""}</small></div>`).join(""):`<p class="subtitle">${escapeHtml(d.message||"No references found.")}</p>`;out.querySelectorAll(".crossref-jump").forEach(btn=>btn.onclick=()=>{book=btn.dataset.book;chapter=+btn.dataset.chapter;translation="kjv1769";$("#edition").value=translation;loadChapter().then(()=>{const target=currentVerses.find(v=>v.verse_id===+btn.dataset.verse);if(target){const el=[...$("#scripture").querySelectorAll(".verse")].find(x=>x.querySelector("[data-crossref]")?.dataset.crossref===String(target.verse_id));el?.scrollIntoView({behavior:"smooth",block:"center"});}});});panel.scrollIntoView({behavior:"smooth",block:"nearest"});}
 catch(e){out.textContent=e.message}
}

function openStudyEditor(mode,id,trigger){
 const dialog=$("#studyEditor"),form=$("#studyEditorForm"),label=$("#studyEditorLabel"),note=$("#studyEditorNote");
 const submit=$("#studyEditorSubmit"),cancel=$("#studyEditorCancel"),error=$("#studyEditorError");
 if(dialog.open)return;
 const bookmark=mode==="bookmark";
 const existing=bookmark?null:studyState.notes.find(x=>x.verse_id===id);
 $("#studyEditorTitle").textContent=bookmark?"Save bookmark":existing?"Edit study note":"Write a study note";
 $("#studyEditorLabelField").hidden=!bookmark;
 $("#studyEditorNoteLabel").textContent=bookmark?"Bookmark note (optional)":"Study note";
 label.value="";
 note.value=existing?.note||"";
 error.textContent="";
 submit.disabled=false;cancel.disabled=false;
 cancel.onclick=()=>dialog.close();
 dialog.oncancel=e=>{if(submit.disabled)e.preventDefault()};
 dialog.onclose=()=>{if(trigger?.isConnected)trigger.focus()};
 form.onsubmit=async e=>{
  e.preventDefault();
  if(submit.disabled)return;
  const noteText=note.value.trim();
  if(!bookmark&&!noteText){
   error.textContent="Write a note before saving.";
   note.focus();
   return;
  }
  submit.disabled=true;cancel.disabled=true;error.textContent="";
  try{
   const payload=bookmark?{verse_id:id,label:label.value.trim(),note:noteText}:{verse_id:id,note:noteText};
   await api(bookmark?"/api/bookmarks":"/api/notes",{
    method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify(payload)
   });
   if(!bookmark){
    studyState.notes=studyState.notes.filter(x=>x.verse_id!==id);
    studyState.notes.push({verse_id:id,note:noteText});
    const button=$("#scripture").querySelector(`[data-note="${id}"]`);
    if(button)button.textContent="✎ Edit note";
   }
   dialog.close();
   toast(bookmark?"Passage bookmarked":"Study note saved");
  }catch(e){
   error.textContent="Couldn’t save. "+e.message;
   submit.focus();
  }finally{
   submit.disabled=false;cancel.disabled=false;
  }
 };
 dialog.showModal();
 (bookmark?label:note).focus();
}
async function toggleHighlight(id,current){
 const colors=["gold","green","blue"];
 const next=current?colors[(colors.indexOf(current)+1)%colors.length]:colors[0];
 await api("/api/highlights",{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify({verse_id:id,color:next})});
 toast(`Verse highlighted ${next}`);loadChapter();
}

async function loadPlan(){
 const [summary,days]=await Promise.all([api("/api/plan?day=1"),Promise.all(Array.from({length:30},(_,i)=>api(`/api/plan?day=${i+1}`))) ]);
 const done=summary.completed_count;$("#planProgress").textContent=`${done} / 30 completed`;
 $("#planProgressBar").style.width=`${done/30*100}%`;
 $("#planDays").innerHTML=days.map(d=>`<button class="plan-day ${d.completed?"done":""}" data-day="${d.day}" aria-label="Day ${d.day}${d.completed?", completed":""}">${d.completed?"✓":d.day}</button>`).join("");
 $("#planDays").querySelectorAll("[data-day]").forEach(b=>b.onclick=()=>showPlanDay(+b.dataset.day));
 const next=days.find(d=>!d.completed)||days[29];showPlanDay(next.day);
}
async function showPlanDay(day){
 const d=await api(`/api/plan?day=${day}`);
 $("#planCurrent").innerHTML=`<div class="plan-current-head"><div><div class="eyebrow">DAY ${d.day} OF ${d.total_days}</div><h2>${escapeHtml(d.book)} ${d.chapter}</h2><p class="subtitle">${d.completed?"Completed reading":"Today's suggested reading"}</p></div><button id="planOpen" class="softbtn">Open chapter</button></div><button id="planComplete" class="plan-complete">${d.completed?"✓ Completed · Mark as not read":"Mark day complete"}</button>`;
 $("#planOpen").onclick=()=>{book=d.book_id;chapter=d.chapter;translation="kjv1769";$("#bookSelect").value=book;$("#edition").value=translation;setView("reader")};
 $("#planComplete").onclick=async()=>{await api("/api/plan/progress",{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify({plan_id:"gospels30",day,completed:!d.completed})});loadPlan();toast(d.completed?"Reading day reopened":"Reading day completed")};
}
async function doSearch(e){
 e?.preventDefault();const q=$("#searchInput").value.trim();if(q.length<2){toast("Enter at least two characters");return}
 $("#searchResults").innerHTML='<div class="loading">Searching the library…</div>';
 try{const d=await api(`/api/search?q=${encodeURIComponent(q)}&translation=${translation}`);
 $("#searchResults").innerHTML=d.results.length?d.results.map(x=>`<div class="result"><div class="resulthead"><span>${escapeHtml(x.book_title)} ${x.chapter}:${x.verse}</span><span>${escapeHtml(translation)}</span></div><p>${escapeHtml(x.text)}</p><button data-open="${x.book_id}" data-ch="${x.chapter}">Open passage →</button></div>`).join(""):"<p>No matching passages found in this edition.</p>";
 $("#searchResults").querySelectorAll("[data-open]").forEach(b=>b.onclick=()=>{book=b.dataset.open;chapter=+b.dataset.ch;$("#bookSelect").value=book;renderChapters();setView("reader")});
 }catch(e){$("#searchResults").textContent=e.message}
}
async function loadSaved(){
 const [b,h,study]=await Promise.all([api("/api/bookmarks"),api("/api/history"),api("/api/study")]);
 $("#bookmarkList").innerHTML=b.bookmarks.length?b.bookmarks.map(x=>`<div class="result"><div class="resulthead"><span>${escapeHtml(x.title)} ${x.chapter}:${x.verse}</span><span>${escapeHtml(x.abbreviation)}</span></div><p>${escapeHtml(x.text)}</p>${x.label?`<small>${escapeHtml(x.label)}</small>`:""}${x.note?`<p class="note">${escapeHtml(x.note)}</p>`:""}<button data-del="${x.bookmark_id}">Remove bookmark</button></div>`).join(""):"<p class='subtitle'>No bookmarks saved yet.</p>";
 $("#bookmarkList").querySelectorAll("[data-del]").forEach(b=>b.onclick=async()=>{await api("/api/bookmarks/delete",{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify({bookmark_id:b.dataset.del})});loadSaved();toast("Bookmark removed")});
 $("#notesList").innerHTML=study.notes.length?study.notes.map(x=>`<div class="result"><div class="resulthead"><span>${escapeHtml(x.title)} ${x.chapter}:${x.verse}</span><span>${escapeHtml(x.abbreviation)}</span></div><p class="note">${escapeHtml(x.note)}</p><button data-note-open="${x.verse_id}" data-note-book="${x.book_id||""}" data-note-ch="${x.chapter}" data-note-tr="${x.translation_id}">Open passage</button><button data-note-del="${x.note_id}">Delete note</button></div>`).join(""):"<p class='subtitle'>No personal study notes yet.</p>";
 $("#notesList").querySelectorAll("[data-note-del]").forEach(b=>b.onclick=async()=>{await api("/api/notes/delete",{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify({note_id:b.dataset.noteDel})});loadSaved();toast("Note deleted")});
 $("#notesList").querySelectorAll("[data-note-open]").forEach(b=>b.onclick=()=>{book=b.dataset.noteBook||book;chapter=+b.dataset.noteCh;translation=b.dataset.noteTr;$("#bookSelect").value=book;$("#edition").value=translation;setView("reader")});
 $("#highlightList").innerHTML=study.highlights.length?study.highlights.map(x=>`<div class="result"><div class="resulthead"><span>${escapeHtml(x.title)} ${x.chapter}:${x.verse}</span><span>${escapeHtml(x.abbreviation)} · ${escapeHtml(x.color)}</span></div><button data-highlight-open="${x.book_id||""}" data-hl-ch="${x.chapter}" data-hl-tr="${x.translation_id}">Open passage</button><button data-highlight-del="${x.verse_id}">Remove highlight</button></div>`).join(""):"<p class='subtitle'>No highlighted verses yet.</p>";
 $("#highlightList").querySelectorAll("[data-highlight-del]").forEach(b=>b.onclick=async()=>{await api("/api/highlights",{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify({verse_id:b.dataset.highlightDel,remove:true})});loadSaved();toast("Highlight removed")});
 $("#highlightList").querySelectorAll("[data-highlight-open]").forEach(b=>b.onclick=()=>{book=b.dataset.highlightOpen;chapter=+b.dataset.hlCh;translation=b.dataset.hlTr;$("#bookSelect").value=book;$("#edition").value=translation;setView("reader")});
 $("#historyList").innerHTML=h.history.length?h.history.map(x=>`<div class="result"><div class="resulthead"><span>${escapeHtml(x.title)} ${x.chapter}</span><span>${escapeHtml(x.abbreviation)}</span></div><button data-hbook="${x.book_id}" data-hch="${x.chapter}" data-htr="${x.translation_id}">Continue reading →</button></div>`).join(""):"<p class='subtitle'>Your reading history will appear here.</p>";
 $("#historyList").querySelectorAll("[data-hbook]").forEach(b=>b.onclick=()=>{book=b.dataset.hbook;chapter=+b.dataset.hch;translation=b.dataset.htr;$("#bookSelect").value=book;$("#edition").value=translation;setView("reader")});
}
$("#edition").onchange=()=>{translation=$("#edition").value;$("#compareBtn").disabled=!["kjv1769","web_classic"].includes(translation);compare=false;$("#compareBtn").textContent="Compare KJV / WEB";loadChapter()};
$("#bookSelect").onchange=()=>{book=$("#bookSelect").value;chapter=1;renderChapters();loadChapter()};
$("#prevBtn").onclick=$("#prevBottom").onclick=()=>{if(chapter>1){chapter--;loadChapter()}};
$("#nextBtn").onclick=$("#nextBottom").onclick=()=>{chapter++;loadChapter()};
$("#searchForm").onsubmit=doSearch;
document.querySelectorAll(".navtab").forEach(b=>b.onclick=()=>setView(b.dataset.view));
$("#menuBtn").onclick=()=>$("#sidebar").classList.toggle("open");
$("#themeBtn").onclick=()=>document.body.classList.toggle("dark");
$("#compareBtn").onclick=()=>{if(!["kjv1769","web_classic"].includes(translation))return;compare=!compare;$("#compareBtn").classList.toggle("active",compare);$("#compareBtn").textContent=compare?"Hide comparison":"Compare KJV / WEB";loadChapter()};
init().catch(e=>{$("#scripture").textContent="Unable to open the library: "+e.message});


let lastVerifiedUpdate=null;
function loadUpdateSettings(){
  // Values are stored privately by the Android host; the app never embeds a release endpoint.
  if(window.__updateSettingsLoaded)return;
  window.__updateSettingsLoaded=true;
  const saved=localStorage.getItem("cbl_update_manifest");
  const key=localStorage.getItem("cbl_update_key");
  if(saved)$("#updateManifest").value=saved;
  if(key)$("#updatePublicKey").value=key;
}
async function updateRequest(path){
  const manifestUrl=$("#updateManifest").value.trim(), publicKey=$("#updatePublicKey").value.trim();
  if(!manifestUrl.startsWith("https://")){toast("Enter a secure HTTPS update address");return}
  if(!publicKey){toast("Add the trusted signing public key first");return}
  localStorage.setItem("cbl_update_manifest",manifestUrl);localStorage.setItem("cbl_update_key",publicKey);
  const status=$("#updateStatus"),check=$("#checkUpdates"),install=$("#installUpdate");
  status.textContent="Checking signed release information…";check.disabled=true;install.disabled=true;
  try{
    const d=await api(path,{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify({manifestUrl,publicKey})});
    if(d.error)throw Error(d.error);
    lastVerifiedUpdate=d;
    if(d.updateAvailable){status.textContent=`Verified update ${d.versionName} is available. ${d.releaseNotes||"No release notes supplied."}`;install.disabled=false;}
    else status.textContent=d.message||`No newer version found. Current app version code: ${d.currentVersionCode}.`;
    return d;
  }catch(e){status.textContent=`Update check failed: ${e.message}`;toast("Update check failed");throw e}
  finally{check.disabled=false}
}
$("#checkUpdates").onclick=()=>updateRequest("/api/update/check");
$("#installUpdate").onclick=async()=>{if(!lastVerifiedUpdate?.verified)return;$("#updateStatus").textContent="Downloading and verifying the APK…";$("#installUpdate").disabled=true;try{const d=await updateRequest("/api/update/install");$("#updateStatus").textContent=d.message||"Android installation prompt requested.";}catch(e){$("#updateStatus").textContent=`Install preparation failed: ${e.message}`;}};
