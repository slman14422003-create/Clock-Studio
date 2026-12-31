#!/usr/bin/env python3
"""Generates every widget resource of Clock Studio.

Run from the project root:  python3 gen_widgets.py

Writes (all of them are generated, do not edit by hand):
  res/layout/wl_<widget>_s<style>_<ltr|rtl>.xml   9 widgets x 3 styles x 2 directions
  res/layout/wl_analog_s<style>_<a|w|b>.xml       analog clock, 3 styles x 3 faces
  res/drawable/wb_md_*, wb_mo_*, wb_chip_*, wb_circle_*, wb_cell_on_*, wb_pattern, wd_*  (backgrounds, dials, hands)
  res/values*/colors_widget.xml                    Material (dynamic colour on Android 12+) and Modern palettes
  java/.../WLay.java, WSize.java                   layout ids and per-style font sizes used by the widget classes

Styles: 0 = Material You, 1 = iOS, 2 = Modern (phone-maker style).
"""
import math
import os

RES = 'app/src/main/res'
JAVA = 'app/src/main/java/com/clock/app'
NS = 'xmlns:android="http://schemas.android.com/apk/res/android"'
RADII = [0, 12, 22, 34, 50, 80]

ROLE = {
    0: {'pri': 'md_on_surface', 'sec': 'md_on_surface_variant', 'acc': 'md_primary'},
    1: {'pri': 'text_primary', 'sec': 'text_secondary', 'acc': 'accent'},
    2: {'pri': 'mo_text', 'sec': 'mo_text_sec', 'acc': 'mo_accent'},
}
CHIP = {0: 'wb_chip_md', 1: 'wb_chip', 2: 'wb_chip_mo'}
CIRC = {0: 'wb_circle_md', 1: 'wb_circle', 2: 'wb_circle_mo'}
BGADAPT = {0: 'wb_md_3', 1: 'wb_adaptive_2', 2: 'wb_mo_3'}

REC = {}
CUR = [None, None]


# ----------------------------------------------------------------------------- xml helpers

def tv(id=None, size=14, role='pri', font='sans-serif', style=None, w='wrap_content', h='wrap_content',
       extra='', kind='TextView', lines='singleLine="true"', gravity=None, mt=0, ms=0, me=0, mb=0, weight=None,
       rec=True, em=0, share=100, ph=None):
    st = CUR[1]
    a = []
    if id:
        a.append(f'android:id="@+id/{id}"')
    a.append(f'android:layout_width="{w}"')
    a.append(f'android:layout_height="{h}"')
    if weight is not None:
        a.append(f'android:layout_weight="{weight}"')
    for k, v in (('Top', mt), ('Start', ms), ('End', me), ('Bottom', mb)):
        if v:
            a.append(f'android:layout_margin{k}="{v}dp"')
    a.append(f'android:fontFamily="{font}"')
    a.append('android:includeFontPadding="false"')
    if lines:
        a.append('android:' + lines)
        if 'singleLine' in lines:
            a.append('android:ellipsize="end"')
    a.append(f'android:textColor="@color/{ROLE[st][role]}"')
    a.append(f'android:textSize="{size}sp"')
    if style:
        a.append(f'android:textStyle="{style}"')
    if gravity:
        a.append(f'android:gravity="{gravity}"')
    if ph:
        a.append(f'android:text="@string/{ph}"')
    if extra:
        a.append(extra)
    if id and rec and CUR[0]:
        REC.setdefault((CUR[0], st), {})[id] = (size, 1 if role == 'sec' else 0, em, share)
    return f'<{kind} ' + ' '.join(a) + ' />'


def lin(orient, inner, w='match_parent', h='match_parent', pad=16, gravity=None, weight=None, bg=None, ps=None,
        extra='', id=None):
    a = []
    if id:
        a.append(f'android:id="@+id/{id}"')
    a += [f'android:layout_width="{w}"', f'android:layout_height="{h}"', f'android:orientation="{orient}"']
    if weight is not None:
        a.append(f'android:layout_weight="{weight}"')
    if gravity:
        a.append(f'android:gravity="{gravity}"')
    if bg:
        a.append(f'android:background="@drawable/{bg}"')
    if ps:
        a.append(f'android:paddingStart="{ps[0]}dp" android:paddingTop="{ps[1]}dp" '
                 f'android:paddingEnd="{ps[2]}dp" android:paddingBottom="{ps[3]}dp"')
    elif pad:
        a.append(f'android:padding="{pad}dp"')
    if extra:
        a.append(extra)
    return '<LinearLayout ' + ' '.join(a) + '>\n' + inner + '\n</LinearLayout>'


def spacer(h='0dp', w=None, weight=None):
    if w is None:
        w = '0dp' if weight and h != '0dp' else 'match_parent'
    return (f'<FrameLayout android:layout_width="{w}" android:layout_height="{h}"'
            + (f' android:layout_weight="{weight}"' if weight else '') + ' />')


def icon(id, res, size, role='sec', extra=''):
    col = ROLE[CUR[1]][role]
    return (f'<ImageView android:id="@+id/{id}" android:layout_width="{size}dp" android:layout_height="{size}dp" '
            f'android:importantForAccessibility="no" android:src="@drawable/{res}" android:tint="@color/{col}" {extra}/>')


def clock(id, f12, f24, size, role='pri', font='sans-serif-light', extra='', **k):
    k.setdefault('lines', None)
    return tv(id, size, role, font, kind='TextClock',
              extra=f'android:format12Hour="{f12}" android:format24Hour="{f24}" ' + extra, **k)


def rec_manual(id, size, group=0, em=0, share=100):
    REC.setdefault((CUR[0], CUR[1]), {})[id] = (size, group, em, share)


def round_btn(id, res, size=30, role='sec'):
    st = CUR[1]
    return (f'<FrameLayout android:layout_width="{size}dp" android:layout_height="{size}dp" android:layout_marginStart="6dp" '
            f'android:background="@drawable/{CIRC[st]}" android:id="@+id/{id}_c">'
            f'<ImageView android:id="@+id/{id}" android:layout_width="{size}dp" android:layout_height="{size}dp" '
            f'android:padding="{int(size * 0.27)}dp" android:contentDescription="@string/dhikr_btn_{id[4:].lower()}" '
            f'android:src="@drawable/{res}" android:tint="@color/{ROLE[st][role]}" /></FrameLayout>')


def wrap(direction, body, bg, st=1):
    return f'''<?xml version="1.0" encoding="utf-8"?>
<FrameLayout {NS}
    android:id="@+id/wRoot"
    android:layout_width="match_parent"
    android:layout_height="match_parent"
    android:layoutDirection="{direction}">
    <ImageView
        android:id="@+id/wBg"
        android:layout_width="match_parent"
        android:layout_height="match_parent"
        android:importantForAccessibility="no"
        android:scaleType="fitXY"
        android:src="@drawable/{bg}" />
    <ImageView
        android:id="@+id/wPat"
        android:layout_width="match_parent"
        android:layout_height="match_parent"
        android:importantForAccessibility="no"
        android:scaleType="centerCrop"
        android:src="@drawable/wb_pattern"
        android:tint="@color/{ROLE[st]['pri']}"
                android:visibility="gone" />
    <ImageView
        android:id="@+id/wBorder"
        android:layout_width="match_parent"
        android:layout_height="match_parent"
        android:importantForAccessibility="no"
        android:scaleType="fitXY"
        android:src="@drawable/wb_bd_adaptive_2"
        android:visibility="gone" />
{body}
</FrameLayout>
'''


def line_vertical(h=46):
    return (f'<FrameLayout android:layout_width="2dp" android:layout_height="{h}dp" '
            f'android:background="@drawable/wb_line" />')


# ----------------------------------------------------------------------------- widget bodies

def w_classic(st):
    chip = lin('horizontal', icon('wIcon', 'ic_alarm', 14, 'sec') + '\n' + tv('wS2', 13, 'sec', 'sans-serif-medium', ms=6, ph='ph_alarm'),
               w='wrap_content', h='wrap_content', pad=0, gravity='center_vertical', bg=CHIP[st], ps=(10, 5, 12, 5), id='wChip')
    if st == 0:
        return lin('vertical',
                   clock('wP1', 'h:mm', 'HH:mm', 52, 'pri', 'sans-serif', em=260, ph='ph_time') + '\n' +
                   tv('wA1', 14, 'acc', 'sans-serif-medium', mt=2, ph='ph_date') + '\n' + spacer(h='12dp') + '\n' + chip,
                   gravity='center_vertical', pad=18, id='wBody')
    if st == 1:
        return lin('vertical',
                   clock('wP1', 'h:mm', 'HH:mm', 48, 'pri', 'sans-serif-light', em=250, ph='ph_time') + '\n' +
                   tv('wA1', 14, 'acc', 'sans-serif', style='bold', mt=1, ph='ph_date') + '\n' + spacer(h='10dp') + '\n' + chip,
                   gravity='center_vertical', pad=16, id='wBody')
    return lin('vertical',
               tv('wA1', 13, 'acc', 'sans-serif-medium', style='bold', ph='ph_date', extra='android:letterSpacing="0.04"') + '\n' +
               clock('wP1', 'h:mm', 'HH:mm', 54, 'pri', 'sans-serif-condensed', style='bold', em=240, mt=2, ph='ph_time') + '\n' +
               spacer(h='10dp') + '\n' + chip,
               gravity='center_vertical', pad=18, id='wBody')


def w_digital(st):
    if st == 0:
        left = lin('vertical', clock('wP1', 'h:mm', 'HH:mm', 40, 'pri', 'sans-serif', em=260, share=58, ph='ph_time') + '\n' +
                   tv('wA1', 13, 'acc', 'sans-serif-medium', mt=1), w='wrap_content', h='wrap_content', pad=0)
        right = lin('vertical', tv('wP2', 16, 'pri', 'sans-serif-medium', ph='ph_weekday') + '\n' + tv('wS1', 13, 'sec', mt=2, ph='ph_day_month'),
                    w='wrap_content', h='wrap_content', pad=0, extra='android:paddingStart="14dp"')
        return lin('horizontal', left + '\n' + spacer(h='1dp', weight=1) + '\n' + line_vertical(40) + '\n' + right,
                   gravity='center_vertical', pad=16, id='wBody')
    if st == 1:
        left = lin('vertical', clock('wP1', 'h:mm', 'HH:mm', 42, 'pri', 'sans-serif-light', em=250, share=58, ph='ph_time') + '\n' +
                   tv('wA1', 14, 'acc', style='bold', mt=2), w='wrap_content', h='wrap_content', pad=0)
        right = lin('vertical', tv('wP2', 16, 'pri', 'sans-serif-medium', ph='ph_weekday') + '\n' + tv('wS1', 14, 'sec', mt=3, ph='ph_day_month'),
                    w='wrap_content', h='wrap_content', pad=0, extra='android:paddingStart="14dp"')
        return lin('horizontal', left + '\n' + spacer(h='1dp', weight=1) + '\n' + line_vertical(40) + '\n' + right,
                   gravity='center_vertical', pad=16, id='wBody')
    left = lin('vertical', clock('wP1', 'h:mm', 'HH:mm', 44, 'pri', 'sans-serif-condensed', style='bold', em=240, share=58, ph='ph_time') + '\n' +
               tv('wA1', 12, 'acc', 'sans-serif-medium', style='bold', mt=0), w='wrap_content', h='wrap_content', pad=0)
    right = lin('vertical', tv('wP2', 14, 'acc', 'sans-serif-medium', style='bold', ph='ph_weekday') + '\n' +
                tv('wS1', 12, 'sec', mt=1, ph='ph_day_month'),
                w='wrap_content', h='wrap_content', pad=0, bg=CHIP[2], ps=(14, 6, 14, 6), id='wChip')
    return lin('horizontal', left + '\n' + spacer(h='1dp', weight=1) + '\n' + right, gravity='center_vertical', pad=16, id='wBody')


def w_stack(st):
    sx = 'android:autoSizeMaxTextSize="90sp" android:autoSizeMinTextSize="20sp" android:autoSizeTextType="uniform"'
    if st == 0:
        hf, hs, mf, ms_ = 'sans-serif-medium', None, 'sans-serif', None
        hr, mr = 'acc', 'pri'
    elif st == 1:
        hf, hs, mf, ms_ = 'sans-serif-medium', None, 'sans-serif-light', None
        hr, mr = 'pri', 'sec'
    else:
        hf, hs, mf, ms_ = 'sans-serif-black', None, 'sans-serif-black', None
        hr, mr = 'pri', 'acc'
    date = lin('horizontal', tv('wS1', 13, 'sec', 'sans-serif-medium', style='bold', ph='ph_day_short'), w='wrap_content', h='wrap_content',
               pad=0, gravity='center_vertical', bg=CHIP[st], ps=(10, 4, 10, 4), id='wChip')
    return lin('vertical',
               clock('wP1', 'h', 'HH', 40, hr, hf, w='match_parent', h='0dp', weight=1, extra=sx, gravity='start|bottom', rec=False, ph='ph_hour') + '\n' +
               clock('wP2', 'mm', 'mm', 40, mr, mf, w='match_parent', h='0dp', weight=1, extra=sx, gravity='start|top', rec=False, ph='ph_minute') + '\n' + date,
               pad=16, id='wBody')


def w_date(st):
    if st == 0:
        return lin('vertical',
                   tv('wA1', 16, 'acc', 'sans-serif-medium', ph='ph_weekday') + '\n' +
                   tv('wP1', 72, 'pri', 'sans-serif', em=125, ph='ph_daynum') + '\n' +
                   tv('wS1', 14, 'sec', 'sans-serif-medium', ph='ph_month_year'),
                   gravity='center_vertical', pad=18, id='wBody')
    if st == 1:
        return lin('vertical',
                   tv('wA1', 15, 'acc', 'sans-serif-medium', ph='ph_weekday', extra='android:letterSpacing="0.06"') + '\n' +
                   tv('wP1', 72, 'pri', 'sans-serif-light', em=120, ph='ph_daynum') + '\n' +
                   tv('wS1', 13, 'sec', 'sans-serif-medium', ph='ph_month_year'),
                   gravity='center_vertical', pad=16, id='wBody')
    chip = lin('horizontal', tv('wA1', 13, 'acc', 'sans-serif-medium', style='bold', ph='ph_weekday'), w='wrap_content', h='wrap_content', pad=0,
               gravity='center_vertical', bg=CHIP[2], ps=(12, 5, 12, 5), id='wChip')
    return lin('vertical', chip + '\n' +
               tv('wP1', 80, 'pri', 'sans-serif-condensed', style='bold', em=115, mt=2, ph='ph_daynum') + '\n' +
               tv('wS1', 14, 'sec', 'sans-serif-medium', ph='ph_month_year'),
               gravity='center_vertical', pad=18, id='wBody')


def w_alarm(st):
    if st == 0:
        circ = lin('horizontal', icon('wIcon', 'ic_alarm', 20, 'acc'), w='40dp', h='40dp', pad=0, gravity='center', bg=CIRC[0], id='wCirc')
        head = lin('horizontal', circ + '\n' + tv('wS1', 13, 'sec', 'sans-serif-medium', ms=10, ph='ph_next_alarm'),
                   w='match_parent', h='wrap_content', pad=0, gravity='center_vertical')
        return lin('vertical', head + '\n' + spacer(weight=1) + '\n' +
                   tv('wP1', 42, 'pri', 'sans-serif', em=260, ph='ph_alarm') + '\n' + tv('wA1', 14, 'acc', 'sans-serif-medium', mt=2, ph='ph_day_word'),
                   pad=18, id='wBody')
    if st == 1:
        circ = lin('horizontal', icon('wIcon', 'ic_alarm', 20, 'acc'), w='40dp', h='40dp', pad=0, gravity='center', bg=CIRC[1], id='wCirc')
        head = lin('horizontal', circ + '\n' + tv('wS1', 13, 'sec', 'sans-serif-medium', ms=10, ph='ph_next_alarm'),
                   w='match_parent', h='wrap_content', pad=0, gravity='center_vertical')
        return lin('vertical', head + '\n' + spacer(weight=1) + '\n' +
                   tv('wP1', 38, 'pri', 'sans-serif-light', em=250, ph='ph_alarm') + '\n' + tv('wA1', 14, 'acc', style='bold', mt=2, ph='ph_day_word'),
                   pad=16, id='wBody')
    circ = lin('horizontal', icon('wIcon', 'ic_alarm', 18, 'acc'), w='36dp', h='36dp', pad=0, gravity='center', bg=CIRC[2], id='wCirc')
    head = lin('horizontal', circ + '\n' + tv('wS1', 13, 'sec', 'sans-serif-medium', ms=10, ph='ph_next_alarm'),
               w='match_parent', h='wrap_content', pad=0, gravity='center_vertical')
    chip = lin('horizontal', tv('wA1', 13, 'acc', 'sans-serif-medium', style='bold', ph='ph_day_word'), w='wrap_content', h='wrap_content',
               pad=0, bg=CHIP[2], ps=(12, 4, 12, 4), id='wChip')
    return lin('vertical', head + '\n' + spacer(weight=1) + '\n' +
               tv('wP1', 48, 'pri', 'sans-serif-condensed', style='bold', em=240, ph='ph_alarm') + '\n' + spacer(h='4dp') + '\n' + chip,
               pad=18, id='wBody')


def w_prayer(st):
    chron = ('<Chronometer android:id="@+id/wP2" android:layout_width="wrap_content" android:layout_height="wrap_content" '
             'android:fontFamily="%s" android:includeFontPadding="false" android:textColor="@color/%s" android:textSize="%dsp" %s/>')
    if st == 0:
        ccol = lin('vertical', tv('wS1', 13, 'sec', 'sans-serif-medium', ph='ph_next_prayer') + '\n' +
                   tv('wP1', 32, 'pri', 'sans-serif-medium', mt=1, ph='ph_prayer_name') + '\n' +
                   tv('wA1', 15, 'acc', 'sans-serif-medium', mt=2, ph='ph_prayer_time'),
                   w='0dp', h='wrap_content', pad=0, weight=1)
        rec_manual('wP2', 26, 0)
        cd = lin('vertical', chron % ('sans-serif', ROLE[0]['pri'], 26, '') + '\n' +
                 clock('wS2', 'h:mm', 'HH:mm', 12, 'sec', 'sans-serif', mt=2, rec=True),
                 w='wrap_content', h='wrap_content', pad=0, gravity='center_horizontal', bg=CHIP[0], ps=(18, 10, 18, 10), id='wChip')
        return lin('horizontal', ccol + '\n' + cd, gravity='center_vertical', pad=18, id='wBody')
    if st == 1:
        ccol = lin('vertical', tv('wS1', 13, 'sec', style='bold', ph='ph_next_prayer') + '\n' +
                   tv('wP1', 32, 'pri', 'sans-serif-medium', mt=1, ph='ph_prayer_name') + '\n' +
                   tv('wA1', 15, 'acc', style='bold', mt=2, ph='ph_prayer_time'),
                   w='0dp', h='wrap_content', pad=0, weight=1)
        rec_manual('wP2', 26, 0)
        cd = lin('vertical', chron % ('sans-serif-light', ROLE[1]['pri'], 26, '') + '\n' +
                 clock('wS2', 'h:mm', 'HH:mm', 12, 'sec', 'sans-serif', mt=2),
                 w='wrap_content', h='wrap_content', pad=0, gravity='center_horizontal', bg=CHIP[1], ps=(18, 10, 18, 10), id='wChip')
        return lin('horizontal', ccol + '\n' + cd, gravity='center_vertical', pad=16, id='wBody')
    ccol = lin('vertical', tv('wS1', 12, 'sec', 'sans-serif-medium', ph='ph_next_prayer') + '\n' +
               tv('wP1', 36, 'pri', 'sans-serif-condensed', style='bold', mt=1, ph='ph_prayer_name') + '\n' +
               tv('wA1', 15, 'acc', 'sans-serif-medium', style='bold', mt=2, ph='ph_prayer_time'),
               w='0dp', h='wrap_content', pad=0, weight=1)
    rec_manual('wP2', 28, 0)
    cd = lin('vertical', chron % ('sans-serif-condensed', ROLE[2]['acc'], 28, 'android:textStyle="bold" ') + '\n' +
             clock('wS2', 'h:mm', 'HH:mm', 12, 'sec', 'sans-serif', mt=2),
             w='wrap_content', h='wrap_content', pad=0, gravity='center_horizontal', bg=CHIP[2], ps=(18, 10, 18, 10), id='wChip')
    return lin('horizontal', ccol + '\n' + cd, gravity='center_vertical', pad=18, id='wBody')


def w_prayers(st):
    nf = 'sans-serif-medium'
    hf = {0: 'sans-serif-medium', 1: 'sans-serif', 2: 'sans-serif-condensed'}[st]
    hstyle = 'bold'
    cells = []
    for i in range(5):
        cells.append(lin('vertical', tv(f'wN{i}', 12, 'sec', nf) + '\n' +
                         tv(f'wH{i}', 14, 'pri', hf, style=hstyle, mt=4, gravity='center', lines='maxLines="2"', rec=True),
                         w='0dp', h='wrap_content', pad=0, weight=1, gravity='center', bg='wb_cell_off', ps=(2, 8, 2, 8),
                         extra='android:layout_marginStart="2dp" android:layout_marginEnd="2dp"', id=f'wC{i}'))
    hd = lin('horizontal', tv('wS1', 13, 'sec', 'sans-serif-medium' if st != 1 else 'sans-serif', style='bold' if st == 1 else None,
                              w='0dp', weight=1, ph='ph_city') + '\n' + tv('wS2', 12, 'sec', ph='ph_hijri'),
             w='match_parent', h='wrap_content', pad=0, gravity='center_vertical')
    div = '<FrameLayout android:layout_width="match_parent" android:layout_height="1dp" android:layout_marginTop="8dp" android:background="@drawable/wb_line" />'
    pad = 14 if st == 1 else 16
    return lin('vertical', hd + '\n' + div + '\n' + spacer(weight=1) + '\n' +
               lin('horizontal', '\n'.join(cells), w='match_parent', h='wrap_content', pad=0) + '\n' + spacer(weight=1),
               pad=pad, id='wBody')


def verse_buttons(st, share=True):
    out = round_btn('wBtnNext', 'ic_refresh')
    if share:
        out = round_btn('wBtnShare', 'ic_share') + '\n' + out
    return out


def w_verse(st, kind):
    """Shared layout of the verse-of-the-day widget and the dhikr widget."""
    ico = 'ic_quran' if kind == 'quran' else 'ic_dua'
    lab = lin('horizontal', icon('wIcon', ico, 13, 'sec') + '\n' + tv('wS1', 12, 'sec', 'sans-serif-medium', ms=6, ph='ph_label'),
              w='wrap_content', h='wrap_content', pad=0, gravity='center_vertical', bg=CHIP[st], ps=(10, 4, 12, 4), id='wChip')
    top = lin('horizontal', lab + '\n' + spacer(h='1dp', weight=1) + '\n' + verse_buttons(st), w='match_parent', h='wrap_content', pad=0,
              gravity='center_vertical')
    ex = 'android:lineSpacingMultiplier="1.3" android:ellipsize="end" android:maxLines="8"'
    ph = 'ph_verse' if kind == 'quran' else 'ph_dhikr'
    if st == 0:
        text = tv('wP1', 18, 'pri', 'serif', w='match_parent', h='0dp', weight=1, lines=None, gravity='center', mt=6, extra=ex, rec=False, ph=ph)
        ref = tv('wA1', 13, 'acc', 'sans-serif-medium', w='match_parent', gravity='center', mt=4, ph='ph_source')
        return lin('vertical', top + '\n' + text + '\n' + ref, gravity='center_horizontal', pad=16, id='wBody')
    if st == 1:
        text = tv('wP1', 18, 'pri', 'serif', w='match_parent', h='0dp', weight=1, lines=None, gravity='center', mt=8, extra=ex, rec=False, ph=ph)
        ref = tv('wA1', 13, 'acc', style='bold', w='match_parent', gravity='center', mt=6, ph='ph_source')
        return lin('vertical', top + '\n' + text + '\n' + ref, gravity='center_horizontal', pad=16, id='wBody')
    text = tv('wP1', 18, 'pri', 'serif', style='bold', w='match_parent', h='0dp', weight=1, lines=None, gravity='center', mt=6, extra=ex, rec=False, ph=ph)
    ref = lin('horizontal', tv('wA1', 12, 'acc', 'sans-serif-medium', style='bold', ph='ph_source'), w='wrap_content', h='wrap_content', pad=0,
              gravity='center', bg=CHIP[2], ps=(14, 4, 14, 4), id='wSrc')
    refrow = lin('horizontal', ref, w='match_parent', h='wrap_content', pad=0, gravity='center', extra='android:layout_marginTop="6dp"')
    return lin('vertical', top + '\n' + text + '\n' + refrow, gravity='center_horizontal', pad=16, id='wBody')


WIDGETS = {
    'classic': w_classic, 'digital': w_digital, 'stack': w_stack, 'date': w_date, 'alarm': w_alarm,
    'prayer': w_prayer, 'prayers': w_prayers,
    'quran': lambda st: w_verse(st, 'quran'), 'dhikr': lambda st: w_verse(st, 'dhikr'),
}
# every widget lives on this background in the layout xml; Java replaces it at run time
DEFAULT_LAYOUT_BG = {s: BGADAPT[s] for s in (0, 1, 2)}


# ----------------------------------------------------------------------------- drawables

def w(path, text):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w', encoding='utf-8') as f:
        f.write(text)


def shape(kind='rectangle', solid=None, radius=None, stroke=None, gradient=None):
    s = f'<?xml version="1.0" encoding="utf-8"?>\n<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="{kind}">\n'
    if gradient:
        s += f'    <gradient android:angle="{gradient[0]}" android:startColor="@color/{gradient[1]}" android:endColor="@color/{gradient[2]}" />\n'
    if solid:
        s += f'    <solid android:color="{solid}" />\n'
    if stroke:
        s += f'    <stroke android:width="{stroke[0]}" android:color="{stroke[1]}" />\n'
    if radius is not None:
        s += f'    <corners android:radius="{radius}dp" />\n'
    return s + '</shape>\n'


def gen_drawables():
    d = RES + '/drawable/'
    for r, rad in enumerate(RADII):
        w(d + f'wb_md_{r}.xml', shape(solid='@color/md_surface', radius=rad))
        w(d + f'wb_mo_{r}.xml', shape(gradient=(315, 'mo_bg_start', 'mo_bg_end'), radius=rad))
    w(d + 'wb_chip_md.xml', shape(solid='@color/md_container', radius=100))
    w(d + 'wb_chip_mo.xml', shape(solid='@color/mo_chip', radius=100))
    w(d + 'wb_circle_md.xml', shape('oval', solid='@color/md_container'))
    w(d + 'wb_circle_mo.xml', shape('oval', solid='@color/mo_chip'))
    w(d + 'wb_cell_on_md.xml', shape(solid='@color/md_container', radius=16))
    w(d + 'wb_cell_on_mo.xml', shape(solid='@color/mo_chip', radius=20))
    w(d + 'wb_cell_on.xml', shape(solid='#33808080', radius=14))
    w(d + 'wb_cell_off.xml', shape(solid='#00000000', radius=14))
    # Islamic geometric pattern: a grid of eight-pointed stars (two squares) with small diamonds between them
    cell, n = 40, 5
    paths = []
    for i in range(n):
        for j in range(n):
            cx, cy = cell * i + cell / 2, cell * j + cell / 2
            r = 11.5
            sq1 = [(cx - r, cy - r), (cx + r, cy - r), (cx + r, cy + r), (cx - r, cy + r)]
            rr = r * math.sqrt(2)
            sq2 = [(cx, cy - rr), (cx + rr, cy), (cx, cy + rr), (cx - rr, cy)]
            for sq in (sq1, sq2):
                paths.append('M' + 'L'.join(f'{x:.2f},{y:.2f}' for x, y in sq) + 'Z')
            paths.append(f'M{cx:.2f},{cy - 4:.2f}L{cx + 4:.2f},{cy:.2f}L{cx:.2f},{cy + 4:.2f}L{cx - 4:.2f},{cy:.2f}Z')
    for i in range(n + 1):
        for j in range(n + 1):
            x, y = cell * i, cell * j
            paths.append(f'M{x - 3:.1f},{y:.1f}L{x:.1f},{y - 3:.1f}L{x + 3:.1f},{y:.1f}L{x:.1f},{y + 3:.1f}Z')
    vec = ('<?xml version="1.0" encoding="utf-8"?>\n<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
           '    android:width="200dp" android:height="200dp" android:viewportWidth="200" android:viewportHeight="200">\n'
           f'    <path android:pathData="{"".join(paths)}" android:strokeColor="#FFFFFFFF" android:strokeWidth="0.9" '
           'android:strokeLineJoin="round" />\n</vector>\n')
    w(d + 'wb_pattern.xml', vec)


def polar(cx, cy, r, deg):
    a = math.radians(deg)
    return cx + r * math.sin(a), cy - r * math.cos(a)


def line_path(r1, r2, deg, color, width):
    x1, y1 = polar(100, 100, r1, deg)
    x2, y2 = polar(100, 100, r2, deg)
    return (f'    <path android:pathData="M{x1:.2f},{y1:.2f}L{x2:.2f},{y2:.2f}" android:strokeColor="{color}" '
            f'android:strokeWidth="{width}" android:strokeLineCap="round" />\n')


def dot_path(r, deg, rad, color):
    x, y = polar(100, 100, r, deg)
    return (f'    <path android:pathData="M{x:.2f},{y:.2f}m-{rad},0a{rad},{rad} 0 1,1 {2 * rad},0a{rad},{rad} 0 1,1 -{2 * rad},0" '
            f'android:fillColor="{color}" />\n')


VH = ('<?xml version="1.0" encoding="utf-8"?>\n<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
      '    android:width="200dp" android:height="200dp" android:viewportWidth="200" android:viewportHeight="200">\n')


def face_colors(st, face):
    r = ROLE[st]
    if face == 'a':
        return dict(main=f'@color/{r["pri"]}', soft=f'@color/{r["sec"]}', acc=f'@color/{r["acc"]}', disc=('@color/md_container' if st == 0 else None))
    if face == 'w':
        return dict(main='#FFFFFFFF', soft='#99FFFFFF', acc=('@color/accent' if st == 1 else f'@color/{r["acc"]}' if st == 2 else '#FFFFFFFF'),
                    disc='#26FFFFFF' if st == 0 else None)
    return dict(main='#FF000000', soft='#99000000', acc=('@color/accent' if st == 1 else f'@color/{r["acc"]}' if st == 2 else '#FF000000'),
                disc='#14000000' if st == 0 else None)


def gen_dials():
    d = RES + '/drawable/'
    for face in 'awb':
        # iOS (style 1): 60 ticks, the corrected version of the old dial
        c = face_colors(1, face)
        s = VH
        for k in range(60):
            if k % 5 == 0:
                s += line_path(76, 93, k * 6, c['main'], 5)
            else:
                s += line_path(84, 93, k * 6, c['soft'], 2.6)
        w(d + f'wd_dial_{face}.xml', s + '</vector>\n')
        # Material (style 0): tonal disc and twelve dots
        c = face_colors(0, face)
        s = VH
        if c['disc']:
            s += dot_path(0, 0, 96, c['disc'])
        for k in range(12):
            if k % 3 == 0:
                s += dot_path(78, k * 30, 5, c['acc'])
            else:
                s += dot_path(78, k * 30, 3, c['soft'])
        w(d + f'wd_md_dial_{face}.xml', s + '</vector>\n')
        s = VH
        s += f'    <path android:pathData="M100,118L100,62" android:strokeColor="{c["main"]}" android:strokeWidth="12" android:strokeLineCap="round" />\n'
        w(d + f'wd_md_hour_{face}.xml', s + '</vector>\n')
        s = VH
        s += f'    <path android:pathData="M100,120L100,32" android:strokeColor="{c["main"]}" android:strokeWidth="8" android:strokeLineCap="round" />\n'
        s += ('    <path android:pathData="M100,100m-10,0a10,10 0 1,1 20,0a10,10 0 1,1 -20,0" android:fillColor="%s" />\n' % c['acc'])
        w(d + f'wd_md_min_{face}.xml', s + '</vector>\n')
        # Modern (style 2): bar markers, minute dots, accent hour hand
        c = face_colors(2, face)
        s = VH
        for k in range(60):
            if k % 5 != 0:
                s += dot_path(92, k * 6, 1.1, c['soft'])
        for k in range(12):
            if k % 3 == 0:
                s += line_path(70, 91, k * 30, c['acc'] if k == 0 else c['main'], 7)
            else:
                s += line_path(78, 91, k * 30, c['main'], 4)
        w(d + f'wd_mo_dial_{face}.xml', s + '</vector>\n')
        s = VH + f'    <path android:pathData="M100,114L100,60" android:strokeColor="{c["acc"]}" android:strokeWidth="11" android:strokeLineCap="round" />\n'
        w(d + f'wd_mo_hour_{face}.xml', s + '</vector>\n')
        s = VH + f'    <path android:pathData="M100,122L100,26" android:strokeColor="{c["main"]}" android:strokeWidth="6" android:strokeLineCap="round" />\n'
        s += ('    <path android:pathData="M100,100m-9,0a9,9 0 1,1 18,0a9,9 0 1,1 -18,0" android:fillColor="%s" />\n' % c['main'])
        s += ('    <path android:pathData="M100,100m-3.5,0a3.5,3.5 0 1,1 7,0a3.5,3.5 0 1,1 -7,0" android:fillColor="%s" />\n' % c['acc'])
        w(d + f'wd_mo_min_{face}.xml', s + '</vector>\n')


def gen_analog_layouts():
    for st in (0, 1, 2):
        for face in 'awb':
            pre = {0: 'wd_md_', 1: 'wd_', 2: 'wd_mo_'}[st]
            hour = f'{pre}hour_{face}'
            minute = f'{pre}min_{face}'
            dial = f'{pre}dial_{face}'
            body = f'''    <AnalogClock
        android:id="@+id/wBody"
        android:layout_width="match_parent"
        android:layout_height="match_parent"
        android:dial="@drawable/{dial}"
        android:hand_hour="@drawable/{hour}"
        android:hand_minute="@drawable/{minute}"
        android:padding="12dp" />'''
            w(RES + f'/layout/wl_analog_s{st}_{face}.xml', wrap('ltr', body, BGADAPT[st], st))


def gen_colors():
    light = '''<?xml version="1.0" encoding="utf-8"?>
<resources>
    <!-- Material You palette (static fallback; Android 12+ uses the wallpaper colours, see values-v31) -->
    <color name="md_surface">#F4EFF4</color>
    <color name="md_on_surface">#1D1B20</color>
    <color name="md_on_surface_variant">#49454F</color>
    <color name="md_primary">#6750A4</color>
    <color name="md_container">#E8DEF8</color>
    <color name="md_on_container">#1D192B</color>
    <!-- Modern palette -->
    <color name="mo_bg_start">#FFFFFFFF</color>
    <color name="mo_bg_end">#FFE9EBF5</color>
    <color name="mo_text">#FF14141C</color>
    <color name="mo_text_sec">#FF5F6070</color>
    <color name="mo_accent">#FFE8590C</color>
    <color name="mo_chip">#2EE8590C</color>
</resources>
'''
    night = '''<?xml version="1.0" encoding="utf-8"?>
<resources>
    <color name="md_surface">#2B2930</color>
    <color name="md_on_surface">#E6E0E9</color>
    <color name="md_on_surface_variant">#CAC4D0</color>
    <color name="md_primary">#D0BCFF</color>
    <color name="md_container">#4A4458</color>
    <color name="md_on_container">#E8DEF8</color>
    <color name="mo_bg_start">#FF22222E</color>
    <color name="mo_bg_end">#FF0C0C14</color>
    <color name="mo_text">#FFFFFFFF</color>
    <color name="mo_text_sec">#FFA9AAB8</color>
    <color name="mo_accent">#FFFF9F6B</color>
    <color name="mo_chip">#33FF9F6B</color>
</resources>
'''
    v31 = '''<?xml version="1.0" encoding="utf-8"?>
<resources>
    <color name="md_surface">@android:color/system_neutral1_100</color>
    <color name="md_on_surface">@android:color/system_neutral1_900</color>
    <color name="md_on_surface_variant">@android:color/system_neutral2_700</color>
    <color name="md_primary">@android:color/system_accent1_600</color>
    <color name="md_container">@android:color/system_accent1_100</color>
    <color name="md_on_container">@android:color/system_accent1_900</color>
    <color name="mo_accent">@android:color/system_accent1_600</color>
</resources>
'''
    night31 = '''<?xml version="1.0" encoding="utf-8"?>
<resources>
    <color name="md_surface">@android:color/system_neutral1_800</color>
    <color name="md_on_surface">@android:color/system_neutral1_100</color>
    <color name="md_on_surface_variant">@android:color/system_neutral2_200</color>
    <color name="md_primary">@android:color/system_accent1_200</color>
    <color name="md_container">@android:color/system_accent1_700</color>
    <color name="md_on_container">@android:color/system_accent1_100</color>
    <color name="mo_accent">@android:color/system_accent1_300</color>
</resources>
'''
    w(RES + '/values/colors_widget.xml', light)
    w(RES + '/values-night/colors_widget.xml', night)
    w(RES + '/values-v31/colors_widget.xml', v31)
    w(RES + '/values-night-v31/colors_widget.xml', night31)


# ----------------------------------------------------------------------------- layouts + java tables

def gen_layouts():
    for name, fn in WIDGETS.items():
        for st in (0, 1, 2):
            CUR[0], CUR[1] = name, st
            body = fn(st)
            for d in ('ltr', 'rtl'):
                w(RES + f'/layout/wl_{name}_s{st}_{d}.xml', wrap(d, body, DEFAULT_LAYOUT_BG[st], st))


def gen_java():
    names = list(WIDGETS.keys())
    j = ['package com.clock.app;', '',
         '/** Generated by gen_widgets.py: layout ids of every widget, style and direction. Do not edit. */',
         'final class WLay {', '    private WLay() {', '    }', '']
    for name in names:
        rows = []
        for st in (0, 1, 2):
            rows.append('{R.layout.wl_%s_s%d_ltr, R.layout.wl_%s_s%d_rtl}' % (name, st, name, st))
        j.append(f'    static final int[][] {name.upper()} = {{{", ".join(rows)}}};')
    j.append('    /** [style][face: 0 automatic, 1 white, 2 black] */')
    rows = []
    for st in (0, 1, 2):
        rows.append('{' + ', '.join('R.layout.wl_analog_s%d_%s' % (st, f) for f in 'awb') + '}')
    j.append(f'    static final int[][] ANALOG = {{{", ".join(rows)}}};')
    j.append('')
    j.append('    static int of(int[][] table, int style, boolean rtl) {')
    j.append('        return table[Math.max(0, Math.min(2, style))][rtl ? 1 : 0];')
    j.append('    }')
    j.append('}')
    w(JAVA + '/WLay.java', '\n'.join(j) + '\n')

    s = ['package com.clock.app;', '',
         '/** Generated by gen_widgets.py: font sizes (sp) of every text in every widget design, so Java scaling matches the layout xml.',
         ' *  Each row: view id, size in sp, group (0 main text, 1 secondary text), width in 1/100 em of the longest text (0 = no fit), share of the width in %. */',
         'final class WSize {', '    private WSize() {', '    }', '',
         '    static int[][] of(String widget, int style) {', '        switch (widget + ":" + style) {']
    for (name, st), rows in sorted(REC.items()):
        items = ', '.join('{R.id.%s, %d, %d, %d, %d}' % (i, v[0], v[1], v[2], v[3]) for i, v in rows.items())
        s.append(f'            case "{name}:{st}":')
        s.append(f'                return new int[][]{{{items}}};')
    s += ['            default:', '                return new int[0][];', '        }', '    }', '}']
    w(JAVA + '/WSize.java', '\n'.join(s) + '\n')


def main():
    gen_colors()
    gen_drawables()
    gen_dials()
    gen_layouts()
    gen_analog_layouts()
    gen_java()
    print('ok')


if __name__ == '__main__':
    main()
