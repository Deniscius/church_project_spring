"""Parcours du profil : téléphone enregistré, puis nouvelle adresse e-mail confirmée par un code.
Réponses simulées uniquement. Construire avec VITE_API_BASE_URL=https://api.example.test, puis lancer vite preview.
"""
import asyncio
import json
import os
from urllib.parse import urlparse
from playwright.async_api import async_playwright, expect

FRONT = os.environ.get('PROFILE_TEST_FRONTEND', 'http://127.0.0.1:4173')
if urlparse(FRONT).hostname not in ('localhost', '127.0.0.1'):
    raise RuntimeError('Use a disposable local frontend')
SHOTS = os.environ.get('PROFILE_TEST_SHOTS')

async def main():
    user = {'id': 'fixture-profile', 'publicId': 'fixture-profile', 'username': 'afi.mensah', 'role': 'SUPER_ADMIN', 'isGlobal': True, 'nom': 'Mensah', 'prenom': 'Afi', 'email': 'afi.mensah@missanye.com', 'emailVerified': False, 'telephone': '+22890000000', 'permissions': ['profile:read', 'tenant:manage', 'dashboard:view', 'parish:read', 'parish:manage', 'user:manage']}
    sent = []
    async with async_playwright() as p:
        browser = await p.chromium.launch(executable_path=os.environ.get('CHROMIUM_PATH', '/usr/bin/chromium'), headless=True, args=['--no-sandbox'])
        for name, width, height in (('ordinateur', 1280, 860), ('mobile', 390, 844)):
            profile = dict(user)
            page = await browser.new_page(viewport={'width': width, 'height': height}, device_scale_factor=2)
            await page.add_init_script("localStorage.setItem('church_auth_session','1');localStorage.setItem('church_auth_user'," + json.dumps(json.dumps(user)) + ");")

            async def route(r):
                url, method = r.request.url, r.request.method
                if url.startswith('https://api.example.test'):
                    status, body = 200, dict(profile)
                    if '/auth/me' in url:
                        body = {'user': user, 'paroisses': []}
                    elif '/admin/profile' not in url:
                        body = []
                    elif method in ('PUT', 'POST'):
                        data = r.request.post_data_json
                        sent.append((url.split('.test')[1], data))
                        if method == 'PUT':
                            profile.update(data)
                            body = dict(profile)
                        elif url.endswith('/email'):
                            if data['email'].endswith('@paroise.zz'):
                                status, body = 409, {'message': '« paroise.zz » ne reçoit pas d’e-mails. Vérifiez la fin de l’adresse.'}
                            else:
                                body = {'email': data['email'], 'expiresInMinutes': 10}
                        elif data['code'] != '482913':
                            status, body = 409, {'message': 'Code incorrect. Recopiez les 6 chiffres reçus par e-mail.'}
                        else:
                            profile.update(email='afi.mensah@gmail.com', emailVerified=True)
                            body = dict(profile)
                    await r.fulfill(status=status, content_type='application/json', headers={'Access-Control-Allow-Origin': FRONT, 'Access-Control-Allow-Credentials': 'true', 'Access-Control-Allow-Headers': '*', 'Access-Control-Allow-Methods': '*'}, body=json.dumps(body))
                elif url.startswith(FRONT) or url.startswith(('data:', 'blob:')):
                    await r.continue_()
                else:
                    await r.abort()

            async def shot(step):
                if SHOTS:
                    await page.wait_for_timeout(150)
                    await page.screenshot(path=f'{SHOTS}/{name}-{step}.png')

            await page.route('**/*', route)
            await page.goto(FRONT + '/admin/plateforme')
            notice = page.locator('.email-notice')
            await expect(notice).to_contain_text('Ajoutez votre adresse e-mail')
            await shot('1-invitation')
            await notice.get_by_role('link', name='Ajouter').click()

            await page.locator('#profile-phone').fill('+22890123456')
            await page.get_by_role('button', name='Enregistrer', exact=True).click()
            await expect(page.get_by_text('Modifications enregistrées.')).to_be_visible()
            assert sent[-1][1]['telephone'] == '+22890123456' and sent[-1][1]['email'] == 'afi.mensah@missanye.com'

            await expect(page.locator('.email-notice')).to_have_count(0)
            await page.get_by_role('button', name='Ajouter une adresse').click()
            field = page.locator('#profile-email')
            await expect(field).to_have_value('')
            count = len(sent)
            await field.fill('afi.mensah')
            await page.get_by_role('button', name='Recevoir le code').click()
            await expect(page.get_by_text('Cette adresse est mal écrite')).to_be_visible()
            assert len(sent) == count
            await field.fill('afi@paroise.zz')
            await page.get_by_role('button', name='Recevoir le code').click()
            await expect(page.get_by_text('ne reçoit pas d’e-mails')).to_be_visible()
            assert await page.evaluate('''() => {
                const message = document.getElementById('profile-email-erreur').getBoundingClientRect();
                return document.elementFromPoint(message.left + 4, message.bottom - 4)?.id === 'profile-email-erreur';
            }'''), 'message caché'
            await shot('2-domaine-inconnu')
            await field.fill('afi.mensah@gmial.com')
            await field.press('Tab')
            await expect(page.get_by_text('Vouliez-vous écrire')).to_be_visible()
            await shot('3-faute-de-frappe')
            await page.get_by_role('button', name='afi.mensah@gmail.com').click()
            await page.get_by_role('button', name='Recevoir le code').click()

            code = page.get_by_label('Code reçu')
            await expect(code).to_be_focused()
            await code.fill('111 111')
            await page.get_by_role('button', name='Confirmer l’adresse').click()
            await expect(page.get_by_text('Code incorrect')).to_be_visible()
            await shot('6-mauvais-code')
            await code.fill('482 913')
            await shot('4-code')
            await page.get_by_role('button', name='Confirmer l’adresse').click()
            await expect(page.get_by_text('Confirmée', exact=True)).to_be_visible()
            await expect(page.locator('.email-line')).to_contain_text('afi.mensah@gmail.com')
            await shot('5-confirmee')
            assert await page.evaluate('document.documentElement.scrollWidth <= innerWidth'), 'débordement horizontal'
            await page.close()
        print('PASS: profil, adresse mal écrite, domaine refusé, faute de frappe, mauvais code, adresse confirmée (ordinateur et mobile)')
        await browser.close()

asyncio.run(main())
