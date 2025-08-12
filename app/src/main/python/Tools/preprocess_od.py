import numpy as np
#import matplotlib.pyplot as plt
import cv2
import math
import Tools.filters as filters
#from scipy.misc import imresize

def getLowLimitUpLimit(img_rgb = None, fov = 45, resize_factor = 0.5, k_aa = 300):


    Lab = cv2.cvtColor(img_rgb, cv2.COLOR_RGB2LAB)

    L = Lab[:, :, 2] / 100
    th = filters.isodata(L)

    mask = (1 - ( L < th))

    cleaned   = filters.bwareaopen(mask.astype('bool'), minSize = 500)
    cleaned   = 1 - cleaned
    i_cleaned = filters.bwareaopen(cleaned.astype('bool'), minSize = 500)

    mask      = ~i_cleaned

    stats     =  filters.regionprops(mask, ['major_axis_length', 'minor_axis_length'])

    fovWidth  = stats['major_axis_length'][0]
    minAxisLen= stats['minor_axis_length'][0]

    resizeFactorOD = round(k_aa/minAxisLen, 2)

    dbch = np.array([np.array([fov, minAxisLen*resizeFactorOD])])

    pxr = []
    for x in dbch:
        pxr = np.append(pxr, (x[1]/x[0])) #cellFun equivalent of  pxr = cellfun( @(x)x(2)/x(1) , dbch )';  

    lowerlimit = round((pxr[0]*3))
    upperlimit = round(lowerlimit*1.5)

    return lowerlimit, upperlimit, fovWidth, resizeFactorOD

def preprocess(img_rgb,resizeFactorOD, lowerlimitOD):
    
    sizey_od, sizex_od, _ = img_rgb.shape
    
    sizey_od = math.ceil(sizey_od*resizeFactorOD)
    sizex_od = math.ceil(sizex_od*resizeFactorOD)

    resizedI_OD = cv2.resize(img_rgb, dsize=(sizex_od, sizey_od), interpolation = cv2.INTER_AREA)

    Lab  = cv2.cvtColor(resizedI_OD, cv2.COLOR_RGB2LAB)
    L    = Lab[:, :, 0] / 100
    th   = filters.isodata(L)
    mask = (1 - ( L < th))

    cleaned   = filters.bwareaopen(mask.astype('bool'), minSize = lowerlimitOD*10)
    cleaned   = 1 - cleaned

    i_cleaned = filters.bwareaopen(cleaned.astype('bool'), minSize = lowerlimitOD*10)

    mask      = ~i_cleaned
    
    se      = filters.morphologyDiamond(round(lowerlimitOD))

    mask    = cv2.morphologyEx(mask.astype('uint8'), cv2.MORPH_OPEN, se)
    
    RplusB  = resizedI_OD.copy()

    RplusB  = cv2.normalize( src=RplusB, dst = None, alpha = 0, beta = 1.0, norm_type = cv2.NORM_MINMAX, dtype=cv2.CV_64F)

    combined_image = (RplusB[:,:,0] + RplusB[:,:,2])

    combined_image = combined_image / 2

    _, smallimg = filters.getBigimg(combined_image, mask, lowerlimitOD)

    padded = smallimg.copy()

    smallimg = filters.adapthisteq(smallimg, clip_limit=0.01)

    return smallimg, mask, padded, resizeFactorOD




