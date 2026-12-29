// Run from the repository root. No signing credentials are required.
import {readFileSync,writeFileSync,existsSync,readdirSync} from 'node:fs';
import {join} from 'node:path';
import {execFileSync} from 'node:child_process';
import {createHash} from 'node:crypto';
import assert from 'node:assert/strict';

const [, ,meta,apk,out='version.json']=process.argv;
assert(meta&&apk,'Usage: node docs/update-manifest.mjs release.json signed.apk [output]');
const json=p=>JSON.parse(readFileSync(p,'utf8').replace(/^\uFEFF/,''));
const release=json(meta);
assert.equal(release.draft,false);
assert.equal(release.prerelease,false);
assert.match(release.tag_name,/^v(?:0|[1-9]\d{0,8})(?:\.(?:0|[1-9]\d{0,8})){2}$/);
const versionName=release.tag_name.slice(1);
const fileName='DiChe-v'+versionName+'-release.apk';
const matches=release.assets.filter(a=>a.name===fileName&&a.state==='uploaded');
assert.equal(matches.length,1,'Expected one uploaded signed APK');
const bytes=readFileSync(apk);
const size=bytes.length;
const sha256=createHash('sha256').update(bytes).digest('hex');
assert(size>0&&size<=128*1024*1024);
assert.equal(matches[0].size,size);
assert.equal(matches[0].digest,'sha256:'+sha256);
const root=join(process.env.ANDROID_HOME||process.env.ANDROID_SDK_ROOT,'build-tools');
const tools=join(root,readdirSync(root).filter(s=>/^\d+\.\d+\.\d+$/.test(s)).sort((a,b)=>a.localeCompare(b,'en',{numeric:true})).at(-1));
const cert=execFileSync('java',['-jar',join(tools,'lib','apksigner.jar'),'verify','--print-certs',apk],{encoding:'utf8'});
const signers=[...cert.matchAll(/^Signer #\d+ certificate SHA-256 digest: ([0-9a-f]+)/gm)];
assert.deepEqual(signers.map(m=>m[1]),['a220df74dddde047393a3c69561180194a07b9a89b888a3dd81aefcea4f06bf3']);
const badging=execFileSync(join(tools,process.platform==='win32'?'aapt.exe':'aapt'),['dump','badging',apk],{encoding:'utf8'});
assert(!/^application-debuggable/m.test(badging));
const pkg=badging.match(/^package: name='com\.kawav\.byddashcamsplitter\.probe' versionCode='(\d+)' versionName='([^']+)'/m);
assert(pkg&&pkg[2]===versionName,'Package or version mismatch');
const versionCode=Number(pkg[1]),minSdk=Number(badging.match(/^sdkVersion:'(\d+)'/m)?.[1]);
assert(versionCode>0&&minSdk>0);
if(existsSync(out)){
    const old=json(out);
    const delta=versionName.split('.').map((n,i)=>Number(n)-Number(old.versionName.split('.')[i])).find(d=>d!==0)??0;
    assert(delta>0&&versionCode>old.versionCode||delta===0&&versionCode===old.versionCode&&old.apk.sha256===sha256,'Refusing rollback or replacement');
}
const notes='docs/releases/'+release.tag_name+'.json';
const changelog=existsSync(notes)?json(notes):{'zh-CN':[release.body]};
for(const lang of existsSync(notes)?['zh-CN','zh-TW','en']:['zh-CN']){
    const lines=changelog[lang];
    assert(Array.isArray(lines)&&lines.length&&lines.length<=100&&lines.every(s=>typeof s==='string'&&s.trim()),'Missing release notes for '+lang);
}
assert(release.published_at);
const releaseDate=new Date(release.published_at).toISOString().slice(0,10);
const result=JSON.stringify({schemaVersion:1,versionName,versionCode,releaseDate,channel:'stable',minSdk,apk:{fileName,size,sha256},changelog},null,2)+'\n';
assert(Buffer.byteLength(result)<=65536);
writeFileSync(out,result);
console.log('Verified',fileName,size,sha256);
