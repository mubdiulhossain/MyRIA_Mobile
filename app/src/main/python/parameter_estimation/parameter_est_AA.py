import numpy as np
from parameter_estimation.azzopardi_prediction import azzopardi_prediction

def parameter_est():

	
	##       '3DRIVE', '4HRF',   '5STARE',  '6HRH'
	dbch = np.array([np.array([45,540]),np.array([45,3262]),np.array([35,649]),np.array([45,1631])])

	#dbch = [(45,540), (45,3262), (35,649), (45,1631)]

	pxr = []

	for x in dbch:
		pxr = np.append(pxr, (x[1]/x[0])) #cellFun equivalent of  pxr = cellfun( @(x)x(2)/x(1) , dbch )';  
		

	#print (pxr)
	#pxr = np.transpose(cellfun(lambda x = None: x(2) / x(1),dbch))
	#az = struct.pack('s1',np.array([2.8,7.2,2.7,3.2]),'s2',np.array([1.8,6.4,2.8,2.7]),'r1',np.array([8,23,12,14]),'r2',np.array([16,44,24,24]),'s01',np.array([4.5,0.5,1.25,3]),'s02',np.array([3,0,3,1]),'a1',np.array([0.1,0.4,0.2,0.3]),'a2',np.array([0.1,0.0,0.1,0.1]))

	az = {
		"s1": np.array([2.8,7.2,2.7,3.2]),
		"s2": np.array([1.8,6.4,2.8,2.7]),
		"r1": np.array([8,23,12,14]),
		"r2": np.array([16,44,24,24]),
		"s01": np.array([4.5,0.5,1.25,3]),
		"s02": np.array([3,0,3,1]),
		"a1": np.array([0.1,0.4,0.2,0.3]),
		"a2": np.array([0.1,0.0,0.1,0.1])
	}


	# #       '3DRIVE', '4HRF',   '5STARE',  '6HRH',   '7HUF'     '8HUH'
	# dbch = {[45,540],[45,3262],[35,649],[45,1631],[50,1536],[50,768]}; # [ FOV angle, FOV ]
	# pxr = cellfun( @(x)x(2)/x(1) , dbch )';
	# az  = struct( ...
	#            's1' , { 2.8       7.2     2.7    3.2    5.5     3.9},...  # s1
	#            's2' , { 1.8       6.4     2.8    2.7    3.8     2.2},...  # s2
	#            'r1' , { 8         23      12     14     18      12},...   # r1
	#            'r2' , { 16        44      24     24     32      20},...   # r2
	#           's01' , { 4.5       0.5     1.25   3      6.5     4.2},...  # s01
	#           's02' , { 3         0       3      1      1.4     2.3},...  # s02
	#            'a1' , { 0.1       0.4     0.2    0.3    0.2     0.18},...  # a1
	#            'a2' , { 0.1       0     0.1    0.1    0.1     0.1} ...  # a2
	#            );

	## RIAv17
	#       '1ARIA', '2CHASEDB1','3DRIVE', '4HRF',   '5STARE',  '6HRH',   '7HUF'     '8HUH'
	#        dbch = {[50,739],[30,916],[45,540],[45,3262],[35,649],[45,1631],[50,1536],[50,768]}; # [ FOV angle, FOV ]
	# pxr = cellfun( @(x)x(2)/x(1) , dbch )';
	#        az  = struct( ...
	#             't' , { 0.18     0.185      0.18      0.205   0.195  0.18   0.19    0.18},... # tau
	#            's1' , { 4.9      7.1        2.8       7.4     2.7    3.2    5.5     3.9},...  # s1
	#            's2' , { 2.4      2.8        1.8       6.8     2.8    2.7    3.8     2.2},...  # s2
	#            'r1' , { 16       21         8         26      12     14     18      12},...   # r1
	#            'r2' , { 24       28         16        50      24     24     32      20},...   # r2
	#           's01' , { 4.5      9          4.5       9.5     1.25   3      6.5     4.2},...  # s01
	#           's02' , { 1        1.25       3         0       3      1      1.4     2.3},...  # s02
	#            'a1' , { 0.4      0          0.1       0.4     0.2    0.3    0.2     0.18},...  # a1
	#            'a2' , { 0        0.1        0.1       0.1     0.1    0.1    0.1     0.1} ...  # a2
	#            );

	rmodel,rpred = azzopardi_prediction(pxr,az,False,False)
	#   [rmodel,rpred,rassess] = azzopardi_prediction( pxr , az , 0,0);
	#  dbIdx=8;
	# curPxr=pxr(dbIdx);

	# [rmodel.t(2)*curPxr+rmodel.t(1);
	#np.array([[rmodel.s1(2) * curPxr + rmodel.s1(1)],[rmodel.s2(2) * curPxr + rmodel.s2(1)],[rmodel.r1(2) * curPxr + rmodel.r1(1)],[rmodel.r2(2) * curPxr + rmodel.r2(1)],[rmodel.s01(2) * curPxr + rmodel.s01(1)],[rmodel.s02(2) * curPxr + rmodel.s02(1)],[rmodel.a1(2) * curPxr + rmodel.a1(1)],[rmodel.a2(2) * curPxr + rmodel.a2(1)]])

	return rmodel, rpred;
	