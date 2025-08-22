import numpy as np
#import cosfire as c

from skimage import morphology
#import sys
import cv2
import math
import Tools.preprocess_od as pp_od
import Tools.filters as filters
import Tools.inpaintn as ip



def runProcess(img_rgb, debug = False):

	lowerlimit, upperlimit, _, resize_factor = pp_od.getLowLimitUpLimit(img_rgb = img_rgb, fov = 45, resize_factor = 0.50, k_aa = 300)

	lowerlimitOD = round((lowerlimit+upperlimit)/2)
	
	img, mask, padded, resizeFactorOD = pp_od.preprocess(img_rgb, resize_factor, lowerlimitOD)
	
	halfLowlim = math.ceil((lowerlimit+upperlimit)/4)

	se =  morphology.disk (2)
	ip1 = cv2.morphologyEx(img, cv2.MORPH_OPEN, se)

	J = filters.adapthisteq(ip1, kernel_size = (halfLowlim, halfLowlim), clip_limit = 0.03)


	h = np.full((halfLowlim, halfLowlim),1/halfLowlim**2)
	jF = cv2.filter2D(J, -1, h)
	
	Z = cv2.subtract(jF, J)

	Z = filters.adapthisteq(Z, kernel_size = (halfLowlim, halfLowlim), clip_limit = 0.03)

	level = filters.otsu(Z)
	
	(_, OP) = cv2.threshold(Z, level, 1, cv2.THRESH_BINARY)

	OP = (1-OP) * mask
	
	c = padded * OP
	c[c==0] = np.nan
	
	c = ip.inpaint(c, n=5, verbose=False)
	
	c = cv2.normalize(src = c, dst=None, alpha=0, beta=255, norm_type=cv2.NORM_MINMAX, dtype=cv2.CV_8U)

	upper, lower = canny_auto(c, debug = debug)
	
	circles = find_circles (c, upperlimit, upperlimit, lowerlimit, upper+lower, 2)
	circles = remove_non_roi_circles(OP, mask, circles, upperlimit)
		
	
	return circles, resizeFactorOD

def canny_auto(grayImage, sigma = 0.33, halfLowlim = 3, debug = False):
	blurred = cv2.GaussianBlur(grayImage, (halfLowlim, halfLowlim), 0)
	v = np.median(blurred)

	lower = int(max(0, (1.0 - sigma) * v))
	upper = int(min(255, (1.0 + sigma) * v))

	#cannyEdgeImage = cv2.Canny(blurred, lower, upper)
	
	return upper, lower

def find_circles (c, dst, upperlimit, lowerlimit, param1, param2):

	circles = cv2.HoughCircles(c, cv2.HOUGH_GRADIENT, 1.3, dst, param1=param1, param2=param2, minRadius=lowerlimit, maxRadius=upperlimit)

	if circles is not None:
		
		if circles[0, :].shape[0] > 1:

			param2 += 1
			circles = find_circles (c, dst, upperlimit, lowerlimit, param1, param2)

	return circles



def remove_non_roi_circles(OP, mask, circles, upperlimit):

	if circles is not None:

		s1 = OP.shape[0] - upperlimit
		s2 = OP.shape[1] - upperlimit

		for i in circles[0,:]:

			mi = mask[round(i[1]), round(i[0])]
		
			if i[0] > s2 or i[1] > s1 or mi == 0 or i[0] < upperlimit or i[1] < upperlimit :


				i[0] = 0
				i[1] = 0
				i[2] = 0

	return circles
"""
def create_circular_mask(h, w, center=None, radius=None, resizeFactorOD = 1):

    if center is None: # use the middle of the image
        center = (int(w/2), int(h/2))
    if radius is None: # use the smallest distance between the center and image walls
        radius = min(center[0], center[1], w-center[0], h-center[1])

    Y, X = np.ogrid[:h, :w]
    dist_from_center = np.sqrt((X - (center[0]/resizeFactorOD))**2 + (Y- (center[1]/resizeFactorOD))**2)

    mask = dist_from_center <= radius/resizeFactorOD

    return mask
"""
def drawODCircle(img_shape, circles, resizeFactorOD):

	img_circle = np.zeros((img_shape), dtype = np.uint8)
	img_center = np.zeros((img_shape), dtype = np.uint8)

	if circles is not None:

		for i in circles[0,:]:

			#print (i)
	
			i0 = round(i[0] / resizeFactorOD)
			i1 = round(i[1] / resizeFactorOD)
			i2 = round(i[2] / resizeFactorOD)

			thickness = round(2/resizeFactorOD)

			img_circle = cv2.circle(img_circle,(i0, i1), i2, 255, thickness)
			# draw the center of the circle

			img_center = cv2.line(img_center,(i0,i1),(i0,i1-20),255, thickness)
			img_center = cv2.line(img_center,(i0,i1),(i0,i1+20),255, thickness)
			img_center = cv2.line(img_center,(i0,i1),(i0-20,i1),255, thickness)
			img_center = cv2.line(img_center,(i0,i1),(i0+20,i1),255, thickness)
			#cv2.circle(img_rgb,(i0, i1),round(3/resizeFactorOD),(0,0,255),round(4/resizeFactorOD))

	return img_circle, img_center
"""
def main():

	img_rgb = cv2.cvtColor(cv2.imread(sys.argv[1],1), cv2.COLOR_BGR2RGB)

	circles, resizeFactorOD = runProcess(img_rgb)
	
	if circles is not None:

		img_circle, img_center = drawODCircle((img_rgb.shape[0], img_rgb.shape[1]), circles, resizeFactorOD)

		plt.imshow(img_circle, cmap='gray')
		plt.axis('off')
		plt.show()
		

		plt.imshow(img_center, cmap='gray')
		plt.axis('off')
		plt.show()

	else:
		print ("no circles found")


if __name__ == '__main__':
    main()
"""