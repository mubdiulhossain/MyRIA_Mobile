
#import numpy as np
#import matplotlib.pyplot as plt
import cv2
from skimage import color
import Tools.filters as filters

def preprocess2(img_rgb, threshold_offset = 1.0):

    #img_rgb = np.pad(img_rgb,((20,20),(20,20),(0,0))) # Add some padding to get rid of the white edges in the output vessel image

    resize_factor = 1

    if (img_rgb.shape[0] > 2000 or img_rgb.shape[1] > 2000):
        resize_factor = 0.25

    elif (img_rgb.shape[0] > 1000 or img_rgb.shape[1] > 1000):
        resize_factor = 0.5
    
    resizedI_BV = cv2.resize(img_rgb, dsize=(0, 0),  fx=resize_factor, fy=resize_factor, interpolation = cv2.INTER_AREA)

    Lab = color.rgb2lab(resizedI_BV)

    L = Lab[:, :, 0] / 64
    
    th = filters.isodata(L) * threshold_offset
    
    mask = (1 - ( L < th))

    cleaned   = filters.bwareaopen(mask.astype('bool')   , minSize = 500)
    cleaned   = 1 - cleaned

    i_cleaned = filters.bwareaopen(cleaned.astype('bool'), minSize = 500)
    mask      = ~(i_cleaned.astype('bool'))

    
    G = resizedI_BV[:,:,1]

    oldMask = mask.copy()

    img, mask = filters.getBigimg2(G, mask, pad_size = 50)

    preprcessedImage = filters.adapthisteq(img, kernel_size = None, clip_limit=0.015) #last was 0.015

    stats    = filters.regionprops(oldMask, ['major_axis_length'])
    fovWidth = stats['major_axis_length'][0]
    
    return resizedI_BV, preprcessedImage, mask, fovWidth