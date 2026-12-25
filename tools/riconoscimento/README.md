# Addestramento del riconoscimento

Servono `torch`, `torchvision`, `opencv-python-headless` e circa 80 minuti su due processori.

1. In `dati.py` indica le cartelle di [CMP Facade Database](https://cmp.felk.cvut.cz/~tylecr1/facade/) (base) e delle [facciate di San Pietroburgo](https://github.com/Urban-Research-Lab/building-facades-advertising-dataset).
2. Scarica i pesi di partenza `mobilenetv2_100_ra-b33bc2c4.pth` dalle release di [timm](https://github.com/huggingface/pytorch-image-models).
3. `python3 prepara.py`, poi `python3 addestra.py 30`.
4. `python3 val.py` misura la resa sulle 60 facciate tenute da parte; `aggancia.py` prova la rifinitura dei bordi.
5. `python3 esporta.py modello.pt riconoscimento.bin` crea il file per l'app Android e per il desktop.
