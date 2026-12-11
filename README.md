# Varuosade API

Väike Java programm. Loeb käivitamisel `LE.txt` faili mällu ja annab andmed kätte JSON-ina.

## Käivitamine
1. Pane `LE.txt` kausta, kust programmi käivitad (või kausta `Varuosade-API--HAJUSRAKENDUSED-main/`).
2. Käivita `VaruosadeApi.java`. Faili tee võib anda ka argumendina: `java VaruosadeApi.java tee/LE.txt`
3. Ava `http://localhost:3300/spare-parts?page=1`.

Andmed loetakse ainult käivitamisel. Kui fail muutub, tuleb server uuesti käivitada.
Kui faili ei leia, kirjutab programm teate ja lõpetab.

## Failist
Veerud on tabiga eraldatud, päist pole, igal real on 11 veergu (vigane rida jäetakse vahele).
Fail on enamasti `Windows-1257`, aga mõnes nimes on ka UTF-8 (`ü`, `ß`). Programm parandab need.

Veerud algavad nullist:
* `col0` kood (`sn`)
* `col1` nimetus (`name`)
* `col2`-`col6` laoseis (`stock_1` kuni `stock_5`)
* `col7` on tühi, seda vastuses pole
* `col8` hind ilma käibemaksuta (`netprice`)
* `col9` mark (`brand`)
* `col10` hind käibemaksuga 20% (`price`)

## Päringud
* `/spare-parts?page=2` - lehekülg (30 tk lehel)
* `/spare-parts?name=Laager` - otsing nimetuse järgi
* `/spare-parts?sn=0071028775` - otsing koodi järgi
* `/spare-parts/search/polt` - otsib korraga nimetusest ja koodist
* `/spare-parts?sort=price` - odavaim enne
* `/spare-parts?sort=-price` - kallim enne
* Neid saab kombineerida: `/spare-parts?name=polt&sort=-price&page=2`

Otsing ei vaata suuri ja väikseid tähti. Sorteerimine käib kogu andmestiku peal, mitte ainult ühel lehel.

Sorteerida saab: `sn`, `name`, `brand`, `stock_1`-`stock_5`, `netprice`, `price`.
Arvud sorteeritakse arvudena. Puuduv hind on alati lõpus. Hind `0` on tavaline hind.

## Vastus
```json
{
  "page": 1, "page_size": 30, "total": 108866, "total_pages": 3629,
  "items": [
    {"sn": "00002356517", "name": "Valuveljed",
     "stock_1": 0, "stock_2": 0, "stock_3": 0, "stock_4": 0, "stock_5": 0,
     "netprice": 90.833, "brand": "KIA", "price": 109}
  ]
}
```
Puuduv number on `null`.

## Vead
* `400` - päring on vale (`page` pole positiivne arv, `sort` tundmatu, sama parameeter kaks korda)
* `404` - sellist aadressi pole
* `405` - lubatud on ainult GET
