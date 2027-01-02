# Addestramento del riconoscimento

Servono `torch`, `torchvision`, `opencv-python-headless`, `scipy` e circa 90 minuti su due processori.

1. In `dati.py` indica le cartelle di [CMP Facade Database](https://cmp.felk.cvut.cz/~tylecr1/facade/) (base) e delle [facciate di San Pietroburgo](https://github.com/Urban-Research-Lab/building-facades-advertising-dataset); in `estese.py` quella di CMP «extended». Poi `python3 prepara.py`.
2. `python3 prepara_estese.py` aggiunge le facciate «extended»: le annotazioni a maschera diventano rettangoli, gli edifici già presenti nella prova vengono esclusi e 30 facciate formano una seconda prova.
3. `python3 addestra.py 24` riparte da `modello.pt`, la rete della 0.2.0 (nata dai pesi `mobilenetv2_100_ra-b33bc2c4.pth` di [timm](https://github.com/huggingface/pytorch-image-models), con `carica_timm` in `rete.py`), e scrive `modello3.pt`. `chiudi.py` disegna persiane e tapparelle chiuse su una parte delle foto.
4. `val.py` contiene le misure della resa; `aggancia.py` prova la rifinitura dei bordi.
5. `python3 esporta.py modello3.pt riconoscimento.bin` crea il file per l'app Android e per il desktop.

Non sono stati usati LSAA e 3DOM Semantic Facade, perché la loro licenza vieta l'uso commerciale.
