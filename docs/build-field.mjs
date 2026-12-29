// Build an offline checklist from the same Markdown used in the repository.
import {readFileSync, writeFileSync, mkdirSync} from 'node:fs';
const source=readFileSync(new URL('实车测试清单.md',import.meta.url),'utf8').trim();
const out=new URL('../dist/',import.meta.url);
mkdirSync(out,{recursive:true});
const version=source.match(/v\d+\.\d+\.\d+/)[0];
const escape=s=>s.replaceAll('&','&amp;').replaceAll('<','&lt;').replaceAll('>','&gt;');
const sections=source.split(/^## /m);
const [title,intro]=sections.shift().split('\n').filter(Boolean);
const ids=new Set();
function render(line){
  const m=line.match(/^- \[ \] ([A-F]\d+[a-z]?) (.+)$/);
  if(!m)return '<p>'+escape(line)+'</p>';
  const [,id,task]=m;
  if(ids.has(id))throw Error('Duplicate '+id);
  ids.add(id);
  const options=['通过','异常','跳过'].map((s,i)=>'<label><input type="radio" name="'+id+'" value="'+s+'"><span>'+s+'</span></label>').join('');
  return '<article id="'+id+'"><p><b>'+id+'</b> '+escape(task)+'</p><div class="choice">'+options+
    '</div><textarea rows="1" placeholder="补充时间、现象、报错或耗时…" aria-label="'+id+' 备注"></textarea></article>';
}
const body=sections.map((block,i)=>{
  const [name,...lines]=block.trim().split('\n').filter(Boolean);
  return '<section id="s'+i+'"><h2>'+escape(name)+'</h2>'+lines.map(render).join('')+'</section>';
}).join('\n');
function offline(){
  const el=id=>document.getElementById(id);
  const key='byd-test-'+document.body.dataset.version;
  const tasks=[...document.querySelectorAll('article')];
  const env=el('env');
  let state={};
  try{state=JSON.parse(localStorage.getItem(key))||{};}catch{}
  env.value=state.env||'';
  const now=()=>new Date().toLocaleTimeString('zh-CN',{hour12:false});
  function update(){
    const count=tasks.filter(t=>state[t.id]?.result).length;
    const failures=tasks.filter(t=>state[t.id]?.result==='异常').length;
    el('count').textContent=count+' / '+tasks.length+' 已记录 · '+failures+' 异常';
    el('bar').value=count;
    el('result').value=['DiLink 实车测试 '+document.body.dataset.version,new Date().toLocaleDateString(),
      env.value,...tasks.map(t=>{
        const a=state[t.id]||{};
        return [t.id,a.result||'未测',a.time,a.note].filter(Boolean).join(' ｜ ');
      })].join('\n');
  }
  function save(){
    state.env=env.value;
    try{localStorage.setItem(key,JSON.stringify(state));el('saved').textContent='已暂存于当前浏览器，请在离开前导出结果。';}
    catch{el('saved').textContent='当前浏览器无法暂存，请在关闭前复制或下载结果。';}
    update();
  }
  for(const task of tasks){
    const a=state[task.id]||={};
    const memo=task.querySelector('textarea');
    memo.value=a.note||'';
    memo.oninput=()=>{a.note=memo.value;save();};
    for(const radio of task.querySelectorAll('input')){
      radio.checked=a.result===radio.value;
      radio.onchange=()=>{
        a.result=radio.value;a.time=now();
        if(a.result==='异常'&&!memo.value)memo.placeholder='请记录异常时间、最后一步和报错原文';
        save();
      };
    }
  }
  env.oninput=save;
  el('download').onclick=()=>{
    const url=URL.createObjectURL(new Blob(['\ufeff',el('result').value],{type:'text/plain;charset=utf-8'}));
    const a=document.createElement('a');a.href=url;a.download='DiChe-field-'+Date.now()+'.txt';
    document.body.append(a);a.click();a.remove();setTimeout(()=>URL.revokeObjectURL(url),30000);
  };
  el('copy').onclick=async()=>{
    try{await navigator.clipboard.writeText(el('result').value);el('saved').textContent='已复制结果。';}
    catch{el('result').focus();el('result').select();el('saved').textContent='请长按选择复制，或截屏保存。';}
  };
  update();
}
const html=`<!doctype html><html lang="zh-CN"><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>DiLink 实车测试 · ${version}</title>
<style>
:root{font:16px/1.6 system-ui,sans-serif;color:#17343b;background:#eef5f4;--green:#00685c}
*{box-sizing:border-box}body{max-width:740px;margin:auto;padding:0 12px 48px}
h1{font-size:1.52rem;line-height:1.3;margin:.55em 0}h2{margin:0;font-size:1.16rem}
p{margin:.6em 0}section,header{padding:16px;margin:13px 0;background:white;border-radius:18px;scroll-margin-top:92px}
header{background:#103639;color:white}header small{color:#9af1d3;letter-spacing:.09em}
nav{position:sticky;top:0;padding:8px;background:#eef5f4;z-index:2;font-size:.9rem}
nav div,.choice,.buttons{display:flex;gap:7px;align-items:center}nav div{justify-content:space-between}
progress{display:block;width:100%;height:8px;margin:6px 0 0;accent-color:var(--green)}
a,button{font:inherit;background:var(--green);color:white;padding:9px 13px;border-radius:24px;text-decoration:none;border:0}
nav a:first-child{background:#973e17}#s0{background:#fff5e8;color:#663418}
article{border-top:1px solid #d5e4e1;margin-top:14px;padding:5px 0}
article b{color:var(--green);margin-right:6px}label{flex:1;position:relative}
input{position:absolute;opacity:0}span{display:block;padding:10px 0;border-radius:12px;text-align:center;background:#eef5f4}
input:focus-visible+span{outline:2px solid}input:checked+span{background:var(--green);color:white}
label:nth-child(2) input:checked+span{background:#ae381d}label:last-child input:checked+span{background:#445262}
textarea{display:block;margin-top:9px;width:100%;padding:10px;border:1px solid #c1d3d0;border-radius:11px;font:inherit;resize:vertical;color:inherit;background:white}
#saved{font-size:.92rem;color:#38575a}.buttons{margin:12px 0}button{flex:1}
@media(max-width:365px){nav{font-size:13px}nav a{padding:9px}section{padding:12px}}
@media print{nav,.buttons,textarea:placeholder-shown{display:none}article{break-inside:avoid}*{print-color-adjust:exact}}
</style><body data-version="${version}"><header><small>DiChe　 /　 ${version}</small>
<h1>${escape(title.slice(2))}</h1><p>${escape(intro)}</p>
<strong>异常先拍现场 → 停止共享 → 打开诊断 → 直接保存 ZIP</strong></header>
<nav><div><a href="#s0">异常取证</a><strong id="count"></strong><a href="#report">回传结果</a></div>
<progress id="bar" value="0" max="${ids.size}"></progress></nav>
<section><h2>现场信息</h2><textarea id="env" rows="3" aria-label="现场信息" placeholder="日期、车机版本、手机型号、两端时差、ZIP 文件名"></textarea>
<p>点选结果会记录本机时间。清单不联网，请在离开前导出。<a style="padding:2px 8px" href="#s1">开始测试</a></p></section>
${body}
<section id="report"><h2>测试结果</h2><p id="saved">请另附应用生成的诊断 ZIP。若浏览器不支持下载，可复制文字或截图。</p>
<div class="buttons"><button id="copy">复制结果</button><button id="download">下载 TXT</button></div>
<textarea id="result" rows="12" readonly aria-label="测试结果"></textarea></section>
<script>(${offline.toString()})();</script></body></html>`;
writeFileSync(new URL('DiChe-field.html',out),html);
writeFileSync(new URL('DiChe-field.txt',out),'\ufeff'+source.replaceAll('\n','\r\n'));
console.log(version,ids.size,'items');
