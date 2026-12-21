from pathlib import Path
import base64, re
page=Path('index.html').read_text()
def inline(src):
    return Path(src).read_text()
def data(name,mime):
    return 'data:'+mime+';base64,'+base64.b64encode(Path(name).read_bytes()).decode()
page=re.sub(r'<link rel="stylesheet" href="([^"]+)">',lambda m:'<style>'+inline(m[1])+'</style>',page)
page=re.sub(r'<script src="([^"]+)"></script>',lambda m:'<script>'+inline(m[1])+'</script>',page)
for font in ['inter','jetbrains-mono']:
    name='assets/'+font+'.woff2'
    page=page.replace(name,data(name,'font/woff2'))
page=page.replace('assets/pi.svg',data('assets/pi.svg','image/svg+xml'))
page=page.replace("frame.src='v1.html'","frame.src='"+data('v1.html','text/html')+"'")
licenses='\n'.join(f.read_text() for f in Path('assets').glob('*license.txt'))
page=page.replace('</body>','<!--\n'+licenses+'\nPi mark: https://pi.dev/favicon.svg\n-->\n</body>')
Path('Pi-Remote.html').write_text(page)
