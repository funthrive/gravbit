"""Exercise the production PWA with synthetic microphone input and local request stubs.

Pass the path to a 16 kHz mono speech fixture. The browser has no access to a physical microphone.
"""
from __future__ import annotations
from pathlib import Path
import contextlib, io, json, math, os, secrets, socket, struct, subprocess, sys, tempfile, time, wave
from urllib.parse import urlsplit
from playwright.sync_api import sync_playwright, expect

ROOT=Path(__file__).resolve().parents[1]

@contextlib.contextmanager
def app():
    with socket.socket() as s:
        s.bind(('127.0.0.1',0))
        port=s.getsockname()[1]
    url=f'http://127.0.0.1:{port}'
    process=subprocess.Popen(['node','scripts/serve.mjs'],cwd=ROOT,env={**os.environ,'GRAVBIT_PORT':str(port)},
        stdout=subprocess.PIPE,creationflags=getattr(subprocess,'CREATE_NO_WINDOW',0))
    try:
        assert url.encode() in process.stdout.readline()
        yield url
    finally:
        process.terminate()
        process.wait(8)

def speech_loop(path:Path, source:Path):
    with wave.open(str(source),'rb') as f:
        assert f.getnchannels()==1 and f.getsampwidth()==2 and f.getframerate()==16000
        voice=f.readframes(32000)
    with wave.open(str(path),'wb') as f:
        f.setparams((1,2,16000,0,'NONE','uncompressed'))
        f.writeframes(bytes(12000)+voice+bytes(54000))

def message_stream(answer:str):
    events=[]
    def emit(kind,**data):
        events.append('event: '+kind+'\ndata: '+json.dumps({'type':kind,**data})+'\n\n')
    emit('message_start',message={'id':'mock_msg','type':'message','role':'assistant','model':'deepseek-flash','content':[], 'usage':{'input_tokens':5,'output_tokens':0}})
    emit('content_block_start',index=0,content_block={'type':'thinking','thinking':''})
    emit('content_block_delta',index=0,delta={'type':'thinking_delta','thinking':'NEVER_READ_REASONING'})
    emit('content_block_stop',index=0)
    emit('content_block_start',index=1,content_block={'type':'text','text':''})
    emit('content_block_delta',index=1,delta={'type':'text_delta','text':answer})
    emit('content_block_stop',index=1)
    emit('message_delta',delta={'stop_reason':'end_turn','stop_sequence':None},usage={'output_tokens':4})
    emit('message_stop')
    return ''.join(events)

def check(source:Path):
    with tempfile.TemporaryDirectory() as temp, app() as base, sync_playwright() as pw:
        mic=Path(temp)/'speech.wav'
        speech_loop(mic,source)
        browser=pw.chromium.launch(headless=True,args=['--use-fake-device-for-media-stream','--use-fake-ui-for-media-stream',
            '--use-file-for-fake-audio-capture='+str(mic),'--mute-audio'])
        context=browser.new_context(locale='en-US',service_workers='block',permissions=['microphone'])
        calls=[]
        invalid=[]
        pages=[]
        held=[]
        speech=[]
        test={'hold':False,'long':False}
        key=secrets.token_urlsafe(24)
        def route(r):
            req=r.request
            loc=urlsplit(req.url)
            if req.url.startswith(base+'/'):return r.continue_()
            if loc.hostname!='api.deepseek.com':
                invalid.append(loc.hostname)
                return r.abort()
            headers={'access-control-allow-origin':base,'access-control-allow-headers':'*','access-control-allow-methods':'POST,GET,OPTIONS'}
            if req.method=='OPTIONS':return r.fulfill(status=204,headers=headers)
            if loc.path in ['/models','/v1/models']:
                return r.fulfill(json={'data':[{'id':'deepseek-flash'}]},headers=headers)
            if loc.path=='/user/balance':return r.fulfill(json={'is_available':True,'balance_infos':[]},headers=headers)
            if 'cookie' in req.headers or key not in (req.headers.get('authorization','') + req.headers.get('x-api-key','')):
                invalid.append('credentials')
                return r.abort()
            if loc.path=='/v1/tools/asr':
                data=req.post_data_buffer
                start=data.index(b'RIFF')
                with wave.open(io.BytesIO(data[start:]),'rb') as wav:
                    if not (wav.getnchannels()==1 and wav.getsampwidth()==2 and wav.getframerate()==16000 and 3000<wav.getnframes()<60000):invalid.append('WAV')
                calls.append('asr')
                if test['hold']:
                    held.append(r)
                    return
                return r.fulfill(json={'text':'Question '+str(calls.count('asr'))},headers=headers)
            if loc.path=='/anthropic/v1/messages':
                payload=json.loads(req.post_data_buffer)
                calls.append('answer')
                if not payload['stream']:invalid.append('message mode')
                if calls.count('answer')==2 and 'Question 1' not in json.dumps(payload['messages']):invalid.append('lost context')
                return r.fulfill(body=message_stream('Answer '+str(calls.count('answer'))+' is complete.'),content_type='text/event-stream',headers=headers)
            if loc.path=='/v1/tools/tts':
                payload=json.loads(req.post_data_buffer)
                speech.append(payload['text'])
                calls.append('tts')
                samples=(120000 if test['long'] else 14500)
                tone=b''.join(struct.pack('<h',int(3300*math.sin(n*.085))) for n in range(samples))
                return r.fulfill(body=tone,content_type='audio/pcm',headers=headers)
            invalid.append(loc.path)
            return r.abort()
        context.route('**/*',route)
        p=context.new_page()
        p.set_default_timeout(12000)
        p.on('pageerror',lambda e:pages.append(str(e)[:150].replace(key,'[redacted]')))
        p.add_init_script('''window.__tracks=[];const g=MediaDevices.prototype.getUserMedia;
          MediaDevices.prototype.getUserMedia=async function(...args){const media=await g.apply(this,args);window.__tracks.push(...media.getTracks());return media}''')
        button=lambda name: p.get_by_role('button',name=name,exact=True)
        try:
            p.goto(base)
            p.locator('input[type=password]').first.fill(key)
            button('Enter').click()
            button('Voice call').click()
            button('Start call').click()
            expect(p.get_by_text('Listening',exact=True)).to_be_visible()
            button('Mute').click()
            p.wait_for_timeout(3100)
            assert not calls and not p.evaluate('() => window.__tracks.some(t=>t.readyState==="live")')
            print('mute: no upload or open microphone',flush=True)
            button('Unmute').click()
            for _ in range(180):
                if calls.count('tts')>=2 or button('Listen again').is_visible():break
                p.wait_for_timeout(110)
            assert calls==['asr','answer','tts']*2,calls
            assert speech==['Answer 1 is complete.','Answer 2 is complete.'],speech
            print('two automatic turns with context, speech contains only reply text',flush=True)
            test['long']=True
            for _ in range(100):
                if calls.count('tts')>=3:break
                p.wait_for_timeout(110)
            assert calls.count('tts')==3
            button('Interrupt').click()
            expect(p.get_by_text('Listening',exact=True)).to_be_visible()
            test['hold']=True
            for _ in range(100):
                if held:break
                p.wait_for_timeout(110)
            assert held
            button('End call').click()
            with contextlib.suppress(Exception):held[0].fulfill(json={'text':'LATE_RESULT'},headers={'access-control-allow-origin':base})
            p.wait_for_timeout(1200)
            assert calls.count('answer')==3 and 'LATE_RESULT' not in p.locator('body').inner_text()
            assert not p.evaluate('() => window.__tracks.some(t=>t.readyState==="live")')
            print('interrupt, hang-up, late ASR cancellation and microphone release passed',flush=True)
            assert not pages,pages
            assert not invalid,invalid
        except Exception:
            print('requests',calls,'issues',invalid,pages,'state',p.locator('body').inner_text()[-320:].replace(key,'[redacted]'),flush=True)
            raise
        finally:
            browser.close()
if __name__=='__main__':check(Path(sys.argv[1]).resolve())
