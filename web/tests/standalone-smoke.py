"""Optional offline ZIP round-trip test. Requires Chromium and Python Playwright."""
from pathlib import Path
import io, json, zipfile, socket, sys, os, subprocess, time, urllib.request
from playwright.sync_api import sync_playwright, expect
from urllib.parse import urlsplit

def history(name='Keep', partial=False, corrupt=False):
    stamp='2026-01-01T00:00:00.000Z'
    base=dict(status='FINISHED',thinking_enabled=False,search_enabled=False,accumulated_token_usage=1,inserted_at=stamp)
    session=dict(id=name,title=name,pinned=False,current_message_id=2,inserted_at=stamp,updated_at=stamp,messages=[
        dict(base,id=1,parent_id=None,role='USER',fragments=[dict(type='REQUEST',content='Question '+name)]),
        dict(base,id=2,parent_id=1,role='ASSISTANT',fragments=[dict(type='RESPONSE',content='Answer '+name)])])
    f=io.BytesIO()
    with zipfile.ZipFile(f,'w') as z:
        z.writestr('manifest.json',json.dumps({'export_format_version':3}))
        z.writestr('chat_sessions/'+name+'.json',json.dumps(session))
        if partial:z.writestr('chat_sessions/malformed.json','{')
        z.writestr('chat_session_index.json',json.dumps([{'id':name,'title':'MARKER_TEST_9'}]))
    return f.getvalue().replace(b'MARKER_TEST_9',b'MARKER_TEST_X') if corrupt else f.getvalue()

def run():
    with socket.socket() as s:
        s.bind(('127.0.0.1',0))
        port=s.getsockname()[1]
    base='http://127.0.0.1:'+str(port)
    srv=subprocess.Popen(['node','scripts/serve.mjs'],cwd=Path(__file__).resolve().parents[1],env={**os.environ,'GRAVBIT_PORT':str(port)},creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0),stdout=subprocess.PIPE)
    try:
        assert base.encode() in srv.stdout.readline()
        with sync_playwright() as pw:
            browser=pw.chromium.launch(headless=True)
            ctx=browser.new_context(locale='en-US',accept_downloads=True)
            external=[]
            failures=[]
            def restrict(route):
                if not route.request.url.startswith(base+'/'):
                    external.append(urlsplit(route.request.url).hostname)
                    return route.abort()
                route.continue_()
            ctx.route('**/*',restrict)
            p=ctx.new_page()
            p.set_default_timeout(5500)
            p.on('pageerror',lambda err:failures.append(str(err)[:180]))
            p.goto(base+'/')
            button=p.get_by_role('button',name='View or import chats without a key')
            expect(button).to_be_visible()
            p.evaluate("() => navigator.serviceWorker.ready.then(() => true)")
            print('PWA ready',flush=True)
            button.click()
            def data():
                p.locator('button[aria-haspopup="menu"]').last.click()
                p.get_by_role('menuitem',name='Settings').click()
                p.get_by_text('Data',exact=True).first.click()
            def load(blob):
                p.locator('input[type=file][accept*="zip"]').last.set_input_files(dict(name='archive.zip',mimeType='application/zip',buffer=blob))
                p.get_by_role('button',name='Start merge',exact=True).click()
            data()
            print('data controls ready',flush=True)
            load(history())
            expect(p.get_by_text('Merge complete:',exact=False)).to_be_visible()
            print('imported',flush=True)
            load(history())
            expect(p.get_by_text('Already up to date',exact=False)).to_be_visible()
            load(history('Partial',partial=True))
            expect(p.get_by_text('Skipped 1 unreadable',exact=False)).to_be_visible()
            load(history('Corrupt',corrupt=True))
            expect(p.get_by_text('The file is incomplete',exact=False)).to_be_visible()
            with p.expect_download() as pending:
                p.get_by_role('button',name='Download',exact=True).last.click()
            with zipfile.ZipFile(pending.value.path()) as archive:
                assert archive.testzip() is None
                assert {f for f in archive.namelist() if f.startswith('chat_sessions/')}=={'chat_sessions/Keep.json','chat_sessions/Partial.json'}
                assert b'Answer Keep' in archive.read('chat_sessions/Keep.json')
            print('duplicate, partial, corruption rollback, export verified',flush=True)
            ctx.set_offline(True)
            p.goto(base+'/byok/app',wait_until='domcontentloaded')
            expect(button).to_be_visible()
            button.click()
            expect(p.get_by_text('Keep',exact=True).first).to_be_visible()
            p.get_by_text('Keep',exact=True).first.click()
            expect(p.get_by_text('Answer Keep',exact=False).first).to_be_visible()
            data()
            with p.expect_download() as again:
                p.get_by_role('button',name='Download',exact=True).last.click()
            with zipfile.ZipFile(again.value.path()) as offline:
                assert b'Answer Keep' in offline.read('chat_sessions/Keep.json')
            assert not failures, failures
            print('offline re-entry, local chat read and export verified')
            assert not external, external
            browser.close()
    except Exception as err:
        print(type(err).__name__, str(err)[:600])
        raise
    finally:
        srv.terminate()
        srv.wait(8)
run()
