from skimage import measure, exposure, img_as_ubyte
from skimage.filters import threshold_isodata, threshold_otsu
from skimage import morphology, measure, exposure, color
from PIL import Image, ImageOps
import math
import numpy as np
import cv2
import io

def adapthisteq(image, kernel_size = None, clip_limit=0.01):
    return exposure.equalize_adapthist(image, kernel_size=kernel_size, clip_limit=clip_limit)

def bwareaopen(bwImage, minSize = 64):
    return morphology.remove_small_objects (bwImage, min_size = minSize)

def morphologyDiamond (r):
    return morphology.diamond(r)

def morphologySquare  (width):
    return morphology.square(width)

def isodata(img):
    return threshold_isodata(img)

def otsu(img):
    return threshold_otsu(img)

def regionprops(img, properties):
    return measure.regionprops_table(img.astype(np.uint8), properties=properties)

def fakepad(img,mask,erosionsize = 1,iterations = 50): 
    
    # select a single channel
    one_channel = img

    # reset binary_global for the each channel
    binary_global = mask.copy()

    # erode by 5 px to get rid of unusual edges from original image
    #print(erosionsize)
    binary_global = morphology.binary_erosion(binary_global, morphology.disk(erosionsize))

    # turn everything less than the threshold to 0
    one_channel = one_channel * binary_global
    
    # update pixels one at a time
    for jj in range(iterations):

        # get 1 px ring of to update
        px_to_update = np.logical_xor(morphology.binary_dilation(binary_global, morphology.disk(1)), binary_global)

        # update those pixels with the average of their neighborhood
        x, y = np.where(px_to_update == 1)

        for x, y in zip(x,y):
            # make 3 x 3 px slices
            slices = np.s_[(x-1):(x+2), (y-1):(y+2)]

            # update a single pixel

            if np.sum(binary_global[slices]) == 0:
                div = 1
            else:
                div = np.sum(binary_global[slices])
            #print (np.sum(binary_global[slices]))
            one_channel[x, y] = (np.sum(one_channel[slices] * binary_global[slices]) / div)      

        # update original image
        img = one_channel

        # increase binary_global by 1 px dilation
        binary_global = morphology.binary_dilation(binary_global, morphology.disk(1))

    return img

def getBigimg(img, mask, lowerlimit): 
    
    #print (img.shape)

    padpxl = lowerlimit
    padpxlhalf = math.ceil(padpxl / 2)

    #print("padpxlhalf")
    #print(padpxlhalf)

    bigimg  = np.pad(img , padpxlhalf, 'constant', constant_values=0)
    bigmask = np.pad(mask, padpxlhalf, 'constant', constant_values=0)

    #print("round(padpxl/10)")
    #print(round(padpxl / 10))

    bigimg   = fakepad(bigimg, bigmask, erosionsize = math.ceil(padpxl / 10) , iterations = padpxl)
    smallimg = bigimg[padpxlhalf:-padpxlhalf, padpxlhalf:-padpxlhalf]

    #print (smallimg.shape)

    return bigimg, smallimg


def getBigimg2(img, mask, pad_size = 0): 
    

    bigimg  = np.pad(img , pad_size, 'constant', constant_values=0)
    bigmask = np.pad(mask, pad_size, 'constant', constant_values=0)

    #print("round(padpxl/10)")
    #print(round(padpxl / 10))

    bigimg   = fakepad(bigimg, bigmask, erosionsize = 5, iterations = 20)
    smallimg = bigimg[pad_size:-pad_size, pad_size:-pad_size]

    #print (smallimg.shape)

    return bigimg, bigmask

def resize_with_padding(img, expected_size):
    img = Image.fromarray(img.astype(np.uint8))

    img.thumbnail((expected_size[0], expected_size[1]))
    # print(img.size)
    delta_width = expected_size[0] - img.size[0]
    delta_height = expected_size[1] - img.size[1]
    pad_width = delta_width // 2
    pad_height = delta_height // 2
    padding = (pad_width, pad_height, delta_width - pad_width, delta_height - pad_height)
    
    return np.asarray(ImageOps.expand(img, padding))

def increase_brightness(img, value=30):
    hsv = cv2.cvtColor(img, cv2.COLOR_BGR2HSV)
    h, s, v = cv2.split(hsv)

    lim = 255 - value
    v[v > lim] = 255
    v[v <= lim] += value

    final_hsv = cv2.merge((h, s, v))
    img = cv2.cvtColor(final_hsv, cv2.COLOR_HSV2BGR)
    return img

def removeNonROI(img, threshold_offset = 1.0):
    
    Lab = color.rgb2lab(img)

    L = Lab[:, :, 0] / 64
    th = isodata(L) * threshold_offset

    #print (th)
    
    mask = (1 - ( L < th))
    #mask = ~( np.where(L < th, 1, 0))

    #print (np.unique(mask))

    cleaned   = bwareaopen(mask.astype('bool')   , minSize = 500)
    cleaned   = 1 - cleaned

    i_cleaned = bwareaopen(cleaned.astype('bool'), minSize = 500)
    mask      = ~(i_cleaned.astype('bool'))


    mask = (mask*255).astype(np.uint8)
    #print (mask.dtype)
    canny = cv2.Canny(mask, 127, 255, 1)
    cnts = cv2.findContours(canny, cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_SIMPLE)
    cnts = cnts[0] if len(cnts) == 2 else cnts[1]
    cnts = sorted(cnts, key=cv2.contourArea)

    top = []
    left = []
    bot = []
    right = []
    for c in cnts:
        x, y, w, h = cv2.boundingRect(c)
        top.append(y)
        bot.append(y+h)
        left.append(x)
        right.append(x+w)

    t, l, b, r = (min(top), min(left), max(bot), max(right))
    return t, l, b, r

def encodeImageToByteArray(img):

	with io.BytesIO() as output_bytes:
		PIL_image = Image.fromarray(img_as_ubyte(img.astype(np.uint8)))
		PIL_image.save(output_bytes, 'PNG')
		bytes_data = output_bytes.getvalue()
		
	return bytes_data

def imageByteArrayToImage(imageBytes):
	img = cv2.imdecode(np.frombuffer(bytes(imageBytes), np.uint8), cv2.IMREAD_UNCHANGED)
	return cv2.cvtColor(img, cv2.COLOR_BGR2RGB)
