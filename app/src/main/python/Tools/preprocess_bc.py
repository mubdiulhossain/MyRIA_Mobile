
#import numpy as np
#import matplotlib.pyplot as plt
import cv2
import numpy as np
from skimage import color, filters, morphology, measure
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

def preprocess_optimized(img_rgb: np.ndarray, threshold_offset: float = 1.0):
    """
    Preprocess fundus RGB image for vessel segmentation.

    Steps:
    1. Resize large images to reduce computation.
    2. Convert to Lab color space and normalize L channel.
    3. Threshold L channel using Isodata method.
    4. Clean mask using morphological operations.
    5. Apply adaptive histogram equalization.

    Parameters
    ----------
    img_rgb : np.ndarray
        Input RGB image.
    threshold_offset : float
        Multiplicative offset for thresholding.

    Returns
    -------
    resizedI_BV : np.ndarray
        Resized RGB image.
    preprocessedImage : np.ndarray
        Preprocessed grayscale image after adapthisteq.
    mask : np.ndarray
        Final binary mask of FOV.
    fovWidth : float
        Approximate field-of-view width from mask.
    """
    
    # Resize based on image dimensions
    h, w = img_rgb.shape[:2]
    if max(h, w) > 2000:
        resize_factor = 0.25
    elif max(h, w) > 1000:
        resize_factor = 0.5
    else:
        resize_factor = 1.0

    resizedI_BV = cv2.resize(img_rgb, dsize=(0, 0), fx=resize_factor, fy=resize_factor, interpolation=cv2.INTER_AREA)

    # Convert to Lab and normalize L channel
    Lab = color.rgb2lab(resizedI_BV)
    L = Lab[:, :, 0] / 64.0

    # Threshold using Isodata
    th = filters.threshold_isodata(L) * threshold_offset
    mask = ~(L < th)

    # Morphological cleaning
    mask = morphology.remove_small_objects(mask, min_size=500)
    mask = ~morphology.remove_small_objects(~mask, min_size=500)

    # Use green channel for preprocessing
    G = resizedI_BV[:, :, 1]

    # Save old mask for FOV stats
    oldMask = mask.copy()

    # Custom function to crop/pad image (assume filters.getBigimg2 exists)
    img, mask = filters.getBigimg2(G, mask, pad_size=50)

    # Adaptive histogram equalization
    preprocessedImage = filters.adapthisteq(img, kernel_size=None, clip_limit=0.015)

    # Compute FOV width from mask
    props = measure.regionprops(oldMask.astype(int))
    if len(props) > 0:
        fovWidth = props[0].major_axis_length
    else:
        fovWidth = min(resizedI_BV.shape[:2])

    return resizedI_BV, preprocessedImage, mask, fovWidth