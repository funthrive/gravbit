"""Verify camera EXIF orientation at the browser's actual multipart upload boundary."""
from pathlib import Path
from email.parser import BytesParser
from email.policy import default
import contextlib,io,os,socket,subprocess,secrets
from urllib.parse import urlsplit
from PIL import Image
from playwright.sync_api import sync_playwright

ROOT=Path(__file__).resolve().parents[1]
@contextlib.contextmanager
def server():
    with socket.socket() as sock:
        sock.bind(('127.0.0.1',0))
        port=sock.getsockname()[1]
    base=f'http://127.0.0.1:{port}'
    srv=subprocess.Popen(['node','scripts/serve.mjs'],cwd=ROOT,env={**os.environ,'GRAVBIT_PORT':str(port)},
                         creationflags=getattr(subprocess,'CREATE_NO_WINDOW',0),stdout=subprocess.PIPE)
    try:
        assert base.encode() in srv.stdout.readline()
        yield base
    finally:
        srv.terminate()
        srv.wait(8)

def fixture(page,tag):
    # Test-only asymmetric six-colour grid, generated in the browser.
    return bytes(page.evaluate("""async tag => {
      const c=document.createElement('canvas'); c.width=300; c.height=200
      const ctx=c.getContext('2d')
      const colors=['#ff0000','#00ff00','#0000ff','#ffff00','#ff00ff','#00ffff']
      colors.forEach((color,i)=>{ctx.fillStyle=color;ctx.fillRect(i%3*100,Math.floor(i/3)*100,100,100)})
      const raw=new Uint8Array(await (await new Promise(r=>c.toBlob(r,'image/jpeg',.98))).arrayBuffer())
      const exif=[255,225,0,34,69,120,105,102,0,0,73,73,42,0,8,0,0,0,1,0,18,1,3,0,1,0,0,0,tag,0,0,0,0,0,0,0]
      return [255,216,...exif,...raw.slice(2)]
    }""",tag))

def main():
    with server() as base,sync_playwright() as pw:
        browser=pw.chromium.launch(headless=True)
        ctx=browser.new_context(locale='en-US',service_workers='block')
        uploads=[]
        external=[]
        def route(r):
            req=r.request
            if req.url.startswith(base+'/'):return r.continue_()
            u=urlsplit(req.url)
            headers={'access-control-allow-origin':base,'access-control-allow-methods':'GET,POST,OPTIONS','access-control-allow-headers':'*'}
            if u.hostname!='api.deepseek.com':
                external.append(u.hostname)
                return r.abort()
            if req.method=='OPTIONS':return r.fulfill(status=204,headers=headers)
            if u.path=='/anthropic/v1/files':
                ct=req.headers['content-type']
                mail=BytesParser(policy=default).parsebytes(b'Content-Type: '+ct.encode()+b'\r\n\r\n'+req.post_data_buffer)
                file=next(x for x in mail.iter_parts() if x.get_param('name',header='content-disposition')=='file')
                data=file.get_payload(decode=True)
                with Image.open(io.BytesIO(data)) as image:
                    rgb=image.convert('RGB')
                    order=''
                    for y in range(50,image.height,100):
                        for x in range(50,image.width,100):
                            cs=rgb.getpixel((x,y))
                            n=sum((c>128)<<bit for bit,c in enumerate(cs))
                            order+={1:'A',2:'B',4:'C',3:'D',5:'E',6:'F'}.get(n,'?')
                    uploads.append((image.size,image.getexif().get(274,1),order))
                return r.fulfill(json={'id':'file-'+str(len(uploads)), 'type':'file', 'filename':file.get_filename(), 'size_bytes':len(data),'mime_type':file.get_content_type()},headers=headers)
            return r.fulfill(json={'data':[]},headers=headers)
        ctx.route('**/*',route)
        page=ctx.new_page()
        page.goto(base)
        page.locator('input[type=password]').fill(secrets.token_urlsafe(22))
        page.get_by_role('button',name='Enter',exact=True).click()
        page.get_by_role('button',name='Voice call',exact=True).wait_for()
        for tag,order in enumerate(['ABCDEF','CBAFED','FEDCBA','DEFABC','ADBECF','DAEBFC','FCEBDA','CFBEAD'],1):
            file={'name':f'orientation-{tag}.jpg','mimeType':'image/jpeg','buffer':fixture(page,tag)}
            page.locator('#chat-file-input').set_input_files(file)
            for _ in range(70):
                if len(uploads)>=tag:break
                page.wait_for_timeout(70)
            assert len(uploads)==tag,(tag,uploads)
            assert uploads[-1]==((200,300) if tag>=5 else (300,200),1,order), (tag,uploads[-1])
        assert not external
        browser.close()
        print('Eight browser JPEG transforms verified from encoded upload bytes, with no external requests.')
if __name__=='__main__':main()
